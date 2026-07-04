package com.ianmusica.android.ui.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.ianmusica.android.navigation.Screen

/**
 * 应用导航控制器：封装 navBackStack + currentRoute 状态以及导航操作。
 *
 * 用 [rememberNavigationController] 在 Composable 中获取实例，
 * 内部状态通过 rememberSaveable 持久化，支持进程/配置变更后恢复。
 */
class NavigationController(
    currentRouteState: MutableState<Screen>,
    navBackStackState: MutableState<List<Screen>>
) {
    var currentRoute: Screen by currentRouteState
        private set

    var navBackStack: List<Screen> by navBackStackState
        private set

    /** 跳转到新路由（与当前相同则忽略）。 */
    fun navigateTo(route: Screen) {
        if (route == currentRoute) return
        navBackStack = navBackStack + route
        currentRoute = route
    }

    /** 切换顶层 Tab：重置返回栈。 */
    fun switchTopLevel(route: Screen) {
        navBackStack = listOf(route)
        currentRoute = route
    }

    /** 返回上一级；若栈空则停在 [default]。 */
    fun backTo(default: Screen) {
        navBackStack = navBackStack.dropLast(1)
        currentRoute = navBackStack.lastOrNull() ?: default
    }

    val canGoBack: Boolean get() = navBackStack.size > 1
}

@Composable
fun rememberNavigationController(initialRoute: Screen = Screen.Listen): NavigationController {
    val currentRouteState = rememberSaveable { mutableStateOf(initialRoute) }
    val navBackStackState = rememberSaveable { mutableStateOf(listOf(initialRoute)) }
    return remember(currentRouteState, navBackStackState) {
        NavigationController(currentRouteState, navBackStackState)
    }
}
