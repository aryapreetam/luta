package io.github.aryapreetam.luta.gradle

import java.net.ServerSocket

object PortAllocator {
    fun allocate(preferredPort: Int? = null): Int {
        if (preferredPort != null && isPortFree(preferredPort)) {
            return preferredPort
        }
        return ServerSocket(0).use { socket ->
            socket.reuseAddress = true
            socket.localPort
        }
    }

    fun isPortFree(port: Int): Boolean {
        return try {
            ServerSocket(port).use { true }
        } catch (_: Exception) {
            false
        }
    }
}
