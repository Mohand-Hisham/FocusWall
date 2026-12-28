package com.focuswall.app.ui.common

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.FamilyRestroom
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Work
import androidx.compose.ui.graphics.vector.ImageVector

/** Keys are stored with schedules; never rename them. */
@Suppress("DEPRECATION")
val scheduleIcons: Map<String, ImageVector> = linkedMapOf(
    "shield" to Icons.Rounded.Shield,
    "work" to Icons.Rounded.Work,
    "school" to Icons.Rounded.School,
    "sleep" to Icons.Rounded.Bedtime,
    "home" to Icons.Rounded.Home,
    "family" to Icons.Rounded.FamilyRestroom,
    "social" to Icons.Rounded.Forum,
    "games" to Icons.Rounded.SportsEsports,
    "limit" to Icons.Rounded.HourglassBottom,
    "count" to Icons.Rounded.TouchApp,
    "read" to Icons.Rounded.MenuBook,
    "sport" to Icons.Rounded.DirectionsRun,
    "meal" to Icons.Rounded.Restaurant,
    "prayer" to Icons.Rounded.Mosque,
)

fun scheduleIcon(key: String): ImageVector = scheduleIcons[key] ?: Icons.Rounded.Shield
