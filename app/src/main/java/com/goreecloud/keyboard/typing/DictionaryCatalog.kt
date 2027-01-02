package com.goreecloud.keyboard.typing

import java.util.Locale

/** Original curated seed terms, not an imported Wikipedia corpus or measured frequencies. */
internal enum class DomainDictionary(val label: String, val seed: String) {
    ENCYCLOPEDIA("General knowledge", "wikipedia wikimedia encyclopedia encyclopedia encyclopedic biography geography history astronomy geology archaeology anthropology ecology mythology taxonomy linguistics philosophy mathematics physics chemistry biology biodiversity civilization palaeontology photosynthesis renaissance democracy cartography cosmology evolution"),
    HOMELAB("Homelab", "homelab homelabbing selfhosting proxmox truenas unraid docker podman kubernetes portainer wireguard tailscale pfsense opnsense grafana prometheus nextcloud opencloud jellyfin immich syncthing zfs vlan subnet hypervisor virtualization container reverseproxy firewall router backup snapshots raid nas dns dhcp ingress nginx caddy traefik vaultwarden"),
    TECHNOLOGY("Technology", "algorithm firmware software hardware android linux kernel kotlin python javascript typescript rust compiler encryption cryptography authentication authorization telemetry database postgres postgresql sqlite redis api sdk oauth webauthn passkey ssh git github repository latency bandwidth accessibility interoperability"),
    DEVELOPMENT("Software development", "refactor regression reproducibility linting debugging instrumentation middleware serialization deserialization idempotent transaction concurrency asynchronous synchronous coroutine endpoint namespace dependency semver immutable rollback migration checksum"),
    SCIENCE("Science", "neuron genome isotope quantum thermodynamics entropy ecosystem microscopy spectroscopy catalyst metabolism molecule chromatography electrophoresis epidemiology hypothesis simulation astronomy"),
    FAMILY("Everyday and family", "appointment groceries household prescription anniversary birthday childcare caregiver homework recipe budget mortgage insurance errands chores laundry vaccination recycling");

    val words get() = seed.split(' ').distinct()
}

internal object DictionaryCatalog {
    const val MAX_PERSONAL = 2_000
    fun normalize(word: String): String? = word.trim().takeIf {
        it.length in 1..SuggestionEngine.MAX_TOKEN && it.all { c -> c in 'a'..'z' || c in 'A'..'Z' }
    }?.lowercase(Locale.ROOT)
    private val OWN = Regex("[A-Za-z]+(?:['-][A-Za-z]+)*")
    /** A word of the person's own keeps its capitals: "GoreeCloud" stays "GoreeCloud". */
    fun own(word: String): String? = word.trim().replace('\u2019', '\'').takeIf { it.length in 1..SuggestionEngine.MAX_TOKEN && OWN.matches(it) }
    fun words(domains: Set<DomainDictionary>, personal: Set<String>): List<String> {
        require(personal.size <= MAX_PERSONAL && personal.all { own(it) == it })
        // Keep exact words protected from fuzzy correction; use curated priority for prefixes.
        return (personal.mapNotNull(::normalize).sorted() + EnglishLexicon.words + DomainDictionary.entries.filter { it in domains }
            .flatMap { it.words }).distinct().also { require(it.size <= SuggestionEngine.MAX_WORDS) }
    }
    /** One word, or a pasted list of them. Null when nothing in it is a word, or when it is too much. */
    fun addAll(current: Set<String>, text: String): Set<String>? {
        val words = text.split(Regex("[\\s,;]+")).filter { it.isNotEmpty() }.map { own(it) ?: return null }
        if (words.isEmpty()) return null
        return (current + words).takeIf { it.size <= MAX_PERSONAL }
    }
    fun add(current: Set<String>, word: String): Set<String>? {
        val written = own(word) ?: return null
        if (written in current) return current
        if (current.size >= MAX_PERSONAL) return null
        return current + written
    }
}
