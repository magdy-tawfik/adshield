// A disposable WireGuard peer for the emulator test, running entirely in userspace.
//
// It exists so the tunnel test can prove real traffic, not just an interface coming up: the app
// connects to this peer, and the test process then fetches a page that only this peer serves.
// Nothing here touches the internet, no relay is involved, and the keys are fixed synthetic
// values that exist only on the test runner.
package main

import (
	"flag"
	"fmt"
	"log"
	"net"
	"net/http"
	"net/netip"
	"os"

	"golang.zx2c4.com/wireguard/conn"
	"golang.zx2c4.com/wireguard/device"
	"golang.zx2c4.com/wireguard/tun/netstack"
)

func main() {
	listenPort := flag.Int("port", 51820, "UDP port to listen on")
	appPubHex := flag.String("app-pub", "", "the app's public key, hex, as wireguard-go expects it")
	logLevel := flag.String("log-level", "error", "error or verbose; verbose logs every handshake packet")
	flag.Parse()

	if *appPubHex == "" {
		log.Fatal("wgpeer: -app-pub is required")
	}

	peerAddr := netip.MustParseAddr("10.9.0.1")
	appAddr := netip.MustParseAddr("10.9.0.2")
	tun, tnet, err := netstack.CreateNetTUN([]netip.Addr{peerAddr}, []netip.Addr{netip.MustParseAddr("1.1.1.1")}, 1420)
	if err != nil {
		log.Fatalf("wgpeer: netstack: %v", err)
	}

	level := device.LogLevelError
	if *logLevel == "verbose" {
		level = device.LogLevelVerbose
	}
	dev := device.NewDevice(tun, conn.NewDefaultBind(), device.NewLogger(level, "wgpeer: "))
	ipc := fmt.Sprintf(
		"private_key=%s\nlisten_port=%d\npublic_key=%s\nallowed_ip=%s/32\n",
		"2222222222222222222222222222222222222222222222222222222222222222",
		*listenPort,
		*appPubHex,
		appAddr.String(),
	)
	if err := dev.IpcSet(ipc); err != nil {
		log.Fatalf("wgpeer: IpcSet: %v", err)
	}
	if err := dev.Up(); err != nil {
		log.Fatalf("wgpeer: up: %v", err)
	}
	defer dev.Close()

	ln, err := tnet.ListenTCP(&net.TCPAddr{IP: net.ParseIP("10.9.0.1"), Port: 8080})
	if err != nil {
		log.Fatalf("wgpeer: listen: %v", err)
	}
	mux := http.NewServeMux()
	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		fmt.Fprintln(w, "ADSHIELD_TUNNEL_OK")
	})
	fmt.Println("wgpeer: ready on udp/" + fmt.Sprint(*listenPort) + " serving http://10.9.0.1:8080/")
	os.Stdout.Sync()
	log.Fatal(http.Serve(ln, mux))
}
