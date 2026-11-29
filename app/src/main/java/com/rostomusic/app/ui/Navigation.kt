package com.rostomusic.app.ui

import android.net.Uri
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController

/**
 * Opens [route] once: nothing happens when that very page (same artist, same album…) is already on
 * screen, and when it is further back in the history the pages above it are closed instead of
 * stacking a new copy. Any other page opens as usual.
 */
fun NavController.go(route: String) {
    val want = Uri.decode(route)
    val stack = currentBackStack.value
    val match = stack.lastOrNull { it.destination.route != null && address(it) == want }
    if (match == null) {
        navigate(route)
        return
    }
    while (currentBackStackEntry != null && currentBackStackEntry !== match) {
        if (!popBackStack()) break
    }
}

/** The page's route with its arguments filled in, as [Routes] writes it (decoded). */
private fun address(entry: NavBackStackEntry): String {
    val pattern = entry.destination.route ?: return ""
    val args = entry.arguments
    return Regex("""\{([^}]+)\}""").replace(pattern) { m -> args?.get(m.groupValues[1])?.toString().orEmpty() }
}
