package com.easypos.platform

import androidx.compose.runtime.Composable

/**
 * Returns a function that opens the platform photo picker. [onResult] gets JPEG/PNG bytes
 * (downscaled on Android and iOS), or null if the user cancels.
 */
@Composable
expect fun rememberImagePicker(onResult: (ByteArray?) -> Unit): () -> Unit
