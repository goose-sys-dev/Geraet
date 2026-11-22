package com.thequartzite.geraet

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

// Temporary placeholders while the real screens are written.
@Composable fun ImagesScreen(app: AppState, wide: Boolean) = Placeholder("Images")
@Composable fun StoryScreen(app: AppState, wide: Boolean) = Placeholder("Story")
@Composable fun ChatScreen(app: AppState, wide: Boolean) = Placeholder("Chat")
@Composable fun StitchScreen(app: AppState, wide: Boolean) = Placeholder("Stitch")
@Composable fun ExtraSettings(app: AppState) {}
@Composable private fun Placeholder(name: String) =
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Dim("$name — coming up") }
