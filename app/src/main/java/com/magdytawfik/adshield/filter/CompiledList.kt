package com.magdytawfik.adshield.filter

/**
 * One blocklist after parsing: its domains are already compiled into hash sets, so the object
 * is small (a few megabytes for the biggest list) and cheap to keep around per list.
 */
class CompiledList(
    val id: String,
    val displayName: String,
    val blocked: DomainSet,
    val exceptions: DomainSet,
    val cosmetic: CosmeticIndex,
    val urlRules: UrlRuleIndex,
    val ruleCount: Int,
    val updatedAtMillis: Long
) {
    val domainCount: Int get() = blocked.size
}
