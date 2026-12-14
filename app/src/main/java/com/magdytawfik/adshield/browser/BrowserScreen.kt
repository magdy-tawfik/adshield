package com.magdytawfik.adshield.browser

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.magdytawfik.adshield.R
import com.magdytawfik.adshield.data.SettingsRepository
import com.magdytawfik.adshield.data.StatsRepository
import com.magdytawfik.adshield.filter.FilterEngine
import com.magdytawfik.adshield.ui.theme.adShieldColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

/** Tabs are lightweight: each one keeps a URL and title, and one WebView renders the active tab. */
data class BrowserTab(val url: String, val title: String = "")

@HiltViewModel
class BrowserViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val engine: FilterEngine,
    private val stats: StatsRepository
) : ViewModel() {

    private val _tabs = MutableStateFlow(listOf(BrowserTab("https://www.google.com")))
    val tabs: StateFlow<List<BrowserTab>> = _tabs.asStateFlow()

    private val _activeIndex = MutableStateFlow(0)
    val activeIndex: StateFlow<Int> = _activeIndex.asStateFlow()

    private val _blockedOnPage = MutableStateFlow(0)
    val blockedOnPage: StateFlow<Int> = _blockedOnPage.asStateFlow()

    val currentSettings: StateFlow<com.magdytawfik.adshield.data.AppSettings> = settings.state

    fun resetPageCounter() {
        _blockedOnPage.value = 0
    }

    /** Called for every subresource the WebView is about to load. */
    fun shouldBlock(url: String): Boolean {
        val blocked = engine.shouldBlockUrl(url)
        if (blocked) {
            _blockedOnPage.value += 1
            stats.record(FilterEngine.hostOf(url) ?: url, null, StatsRepository.Source.BROWSER, true)
        }
        return blocked
    }

    fun cosmeticCss(host: String): String = engine.cosmeticCss(host)

    fun updateActiveUrl(url: String, title: String) {
        val tabs = _tabs.value.toMutableList()
        val index = _activeIndex.value
        if (index in tabs.indices) {
            tabs[index] = tabs[index].copy(url = url, title = title.ifBlank { tabs[index].title })
            _tabs.value = tabs
        }
    }

    fun newTab() {
        if (_tabs.value.size >= MAX_TABS) return
        _tabs.value = _tabs.value + BrowserTab("https://www.google.com")
        _activeIndex.value = _tabs.value.lastIndex
    }

    fun closeTab(index: Int) {
        if (_tabs.value.size <= 1) return
        val tabs = _tabs.value.toMutableList()
        tabs.removeAt(index)
        _tabs.value = tabs
        _activeIndex.value = _activeIndex.value.coerceAtMost(tabs.lastIndex)
    }

    fun selectTab(index: Int) {
        if (index in _tabs.value.indices) {
            _activeIndex.value = index
            _blockedOnPage.value = 0
        }
    }

    companion object {
        const val MAX_TABS = 5
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(viewModel: BrowserViewModel = hiltViewModel()) {
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeIndex by viewModel.activeIndex.collectAsStateWithLifecycle()
    val blockedOnPage by viewModel.blockedOnPage.collectAsStateWithLifecycle()
    val settings by viewModel.currentSettings.collectAsStateWithLifecycle()
    val colors = adShieldColors
    val context = LocalContext.current

    var addressText by remember { mutableStateOf(tabs.getOrNull(activeIndex)?.url ?: "") }
    var progress by remember { mutableStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }

    val blockThirdPartyCookies = settings.blockThirdPartyCookies
    val webView = remember {
        val view = WebView(context)
        val ws = view.settings
        ws.javaScriptEnabled = true
        ws.domStorageEnabled = true
        ws.allowFileAccess = false
        ws.allowContentAccess = false
        ws.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        ws.javaScriptCanOpenWindowsAutomatically = false
        ws.setSupportMultipleWindows(false)
        ws.loadsImagesAutomatically = true
        ws.cacheMode = WebSettings.LOAD_DEFAULT
        ws.userAgentString = ws.userAgentString + " AdShield/1.0"
        android.webkit.CookieManager.getInstance().setAcceptCookie(true)
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(view, !blockThirdPartyCookies)
        view
    }

    DisposableEffect(webView) {
        onDispose {
            runCatching {
                webView.stopLoading()
                webView.destroy()
            }
        }
    }

    LaunchedEffect(webView, settings.browserDarkMode) {
        runCatching {
            if (androidx.webkit.WebViewFeature.isFeatureSupported(
                    androidx.webkit.WebViewFeature.ALGORITHMIC_DARKENING
                )
            ) {
                androidx.webkit.WebSettingsCompat.setAlgorithmicDarkeningAllowed(
                    webView.settings,
                    settings.browserDarkMode
                )
            }
        }
    }

    val injectCosmetic: (WebView) -> Unit = { view ->
        val host = view.url?.let { FilterEngine.hostOf(it) } ?: ""
        val css = viewModel.cosmeticCss(host)
        if (css.isNotEmpty()) {
            val escaped = css.replace("\\", "\\\\").replace("'", "\\'").replace("\n", "")
            val script = """
                (function(){
                  var id='adshield-cosmetic';
                  var existing=document.getElementById(id);
                  if(existing){existing.remove();}
                  var style=document.createElement('style');
                  style.id=id;
                  style.textContent='$escaped';
                  document.documentElement.appendChild(style);
                  if(!window.__adshieldObserver){
                    var timer=null;
                    window.__adshieldObserver=new MutationObserver(function(){
                      if(timer){return;}
                      timer=setTimeout(function(){
                        timer=null;
                        var s=document.getElementById('adshield-cosmetic');
                        if(s){document.documentElement.appendChild(s);}
                      },300);
                    });
                    window.__adshieldObserver.observe(document.documentElement,{childList:true,subtree:true});
                  }
                })();
            """.trimIndent()
            view.evaluateJavascript(script, null)
        }
    }

    val client = remember(webView) {
        object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val url = request?.url?.toString() ?: return null
                if (viewModel.shouldBlock(url)) {
                    // A blocked subresource answers with an empty 204 so the page keeps rendering.
                    return WebResourceResponse("text/plain", "utf-8", 204, "No Content", emptyMap(), null)
                }
                return null
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val url = request?.url?.toString() ?: return true
                if (!url.startsWith("http://") && !url.startsWith("https://")) return true
                if (viewModel.shouldBlock(url)) return true
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                url?.let {
                    addressText = it
                    viewModel.updateActiveUrl(it, view?.title ?: "")
                }
                canGoBack = view?.canGoBack() == true
                canGoForward = view?.canGoForward() == true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                canGoBack = view?.canGoBack() == true
                canGoForward = view?.canGoForward() == true
                view?.let { injectCosmetic(it) }
            }
        }
    }

    val chromeClient = remember(webView) {
        object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progress = newProgress
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                val url = view?.url ?: return
                viewModel.updateActiveUrl(url, title ?: "")
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message?
            ): Boolean = false // popups are always refused
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Address bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.weight(1f)
                ) {
                    TextField(
                        value = addressText,
                        onValueChange = { addressText = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        // The URL is Latin text inside an RTL screen: without an explicit LTR
                        // paragraph direction a trailing slash jumps to the far left.
                        textStyle = androidx.compose.ui.text.TextStyle(
                            textDirection = androidx.compose.ui.text.style.TextDirection.Ltr
                        ),
                        placeholder = { Text(stringResource(R.string.browser_address_hint)) },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        )
                    )
                }
                Spacer(Modifier.size(8.dp))
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.action_reload),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            val target = addressText.trim()
                            if (target.isNotEmpty()) {
                                val url = if (target.startsWith("http")) target else "https://$target"
                                webView.loadUrl(url)
                            } else {
                                webView.reload()
                            }
                        }
                        .padding(6.dp)
                )
            }
        }
        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize(),
                update = { view ->
                    view.webViewClient = client
                    view.webChromeClient = chromeClient
                }
            )
        }

        // Tab strip plus counters
        Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = if (canGoBack) MaterialTheme.colorScheme.onSurface else colors.muted,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { if (webView.canGoBack()) webView.goBack() }
                            .padding(6.dp)
                    )
                    Icon(
                        imageVector = Icons.Filled.ArrowForward,
                        contentDescription = stringResource(R.string.action_forward),
                        tint = if (canGoForward) MaterialTheme.colorScheme.onSurface else colors.muted,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { if (webView.canGoForward()) webView.goForward() }
                            .padding(6.dp)
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = stringResource(R.string.browser_blocked_page, blockedOnPage),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (blockedOnPage > 0) colors.running else colors.muted
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    tabs.forEachIndexed { index, tab ->
                        val active = index == activeIndex
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { viewModel.selectTab(index) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tab.title.ifBlank { tab.url },
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (active) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (tabs.size > 1) {
                                    Spacer(Modifier.size(4.dp))
                                    Icon(
                                        imageVector = Icons.Filled.Clear,
                                        contentDescription = null,
                                        tint = if (active) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clickable { viewModel.closeTab(index) }
                                    )
                                }
                            }
                        }
                    }
                    if (tabs.size < BrowserViewModel.MAX_TABS) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { viewModel.newTab() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "+",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    // Load the active tab when it changes.
    LaunchedEffect(activeIndex) {
        val tab = tabs.getOrNull(activeIndex) ?: return@LaunchedEffect
        viewModel.resetPageCounter()
        addressText = tab.url
        webView.loadUrl(tab.url)
    }
}
