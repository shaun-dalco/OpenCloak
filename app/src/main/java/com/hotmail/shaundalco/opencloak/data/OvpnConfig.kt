package com.hotmail.shaundalco.opencloak.data

/** Checks and cleans OpenVPN configs before they reach the OpenVPN process. */
object OvpnConfig {
    private val allowedOptions = setOf(
        "auth", "auth-nocache", "auth-user-pass", "cipher", "client", "comp-lzo", "compress",
        "connect-retry", "connect-timeout", "data-ciphers", "data-ciphers-fallback", "dev",
        "dev-type", "explicit-exit-notify", "float", "fragment", "hand-window", "keepalive",
        "key-direction", "mssfix", "mute", "nobind", "persist-key", "persist-tun", "ping",
        "ping-restart", "proto", "pull", "rcvbuf", "remote", "remote-cert-tls", "remote-random",
        "reneg-sec", "resolv-retry", "server-poll-timeout", "sndbuf", "tls-cipher", "tls-client",
        "tls-version-min", "tun-mtu", "verb", "verify-x509-name",
    )
    private val allowedBlocks =
        setOf("ca", "cert", "key", "tls-auth", "tls-crypt", "tls-crypt-v2", "extra-certs")
    private val MODERN_CIPHERS = listOf("AES-256-GCM", "AES-128-GCM", "CHACHA20-POLY1305")

    /**
     * Keeps only settings known to be harmless in a config downloaded from a public feed.
     * Returns null when nothing usable is left.
     *
     * With [askForLogin], the server is sent a username and password even if the config leaves that
     * out. VPN Gate's configs do, although its servers can refuse a connection without the login.
     */
    fun sanitise(raw: String, askForLogin: Boolean = false): String? {
        val kept = mutableListOf<String>()
        var block: String? = null
        var keepBlock = false
        var cipher: String? = null
        val seen = mutableSetOf<String>()

        for (line in raw.lineSequence().map { it.trim() }) {
            if (block != null) {
                if (keepBlock) kept += line
                if (line == "</$block>") block = null
                continue
            }
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
            if (line.startsWith("<") && line.endsWith(">")) {
                block = line.substring(1, line.length - 1)
                keepBlock = block in allowedBlocks
                if (keepBlock) {
                    kept += line
                    seen += block
                }
                continue
            }
            val words = line.split(Regex("\\s+"))
            val option = words[0]
            if (option !in allowedOptions) continue
            // A file name here would make OpenVPN read credentials from disk.
            if (option == "auth-user-pass" && words.size > 1) continue
            if (option == "cipher") cipher = words.getOrNull(1)
            seen += option
            kept += line
        }

        if (block != null || "remote" !in seen || "ca" !in seen) return null
        // OpenVPN 2.6 and later refuse the older ciphers these servers use unless they are listed.
        if ("data-ciphers" !in seen) {
            val ciphers = MODERN_CIPHERS + listOfNotNull(cipher).filterNot { it in MODERN_CIPHERS }
            kept.add(0, "data-ciphers " + ciphers.joinToString(":"))
        }
        if (askForLogin && "auth-user-pass" !in seen) kept.add(0, "auth-user-pass")
        return kept.joinToString("\n", postfix = "\n")
    }

    /** The certificates and keys at the end of a config that [sanitise] returned. */
    fun certificates(config: String): String = config.substring(certificatesStart(config))

    fun certificatesStart(config: String): Int = config.indexOf('<').let { if (it < 0) config.length else it }

    /** The first server named in a config, or null when it has none. */
    fun endpoint(config: String): Endpoint? {
        val options = config.lineSequence().map { it.trim().split(Regex("\\s+")) }
        val remote = options.find { it[0] == "remote" && it.size > 1 } ?: return null
        val port = (remote.getOrNull(2) ?: "1194").toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        // OpenVPN uses UDP unless told otherwise.
        val protocol = remote.getOrNull(3) ?: options.find { it[0] == "proto" }?.getOrNull(1) ?: "udp"
        return Endpoint(remote[1], port, udp = protocol.startsWith("udp"))
    }

    /** True when an imported file looks like an OpenVPN client config. */
    fun isClientConfig(raw: String): Boolean =
        raw.lineSequence().any { it.trim().startsWith("remote ") }

    /** True when the server will ask for a username and password the file does not contain. */
    fun needsCredentials(raw: String): Boolean =
        raw.lineSequence().any { it.trim() == "auth-user-pass" } && "<auth-user-pass>" !in raw
}
