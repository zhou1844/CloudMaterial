package com.cloudmusic.md3.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Five independent top-level modules switched via the floating Liquid Glass bottom bar.
 * Order from left to right: 推荐, 精选, 搜索, 漫游, 我的.
 */
enum class TopLevelDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    RECOMMEND("recommend", "推荐", Icons.Rounded.AutoAwesome),
    DISCOVER("discover", "精选", Icons.Rounded.Explore),
    SEARCH("search", "搜索", Icons.Rounded.Search),
    ROAM("roam", "漫游", Icons.Rounded.Radio),
    PROFILE("profile", "我的", Icons.Rounded.Person)
}
