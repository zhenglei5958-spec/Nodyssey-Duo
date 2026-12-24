package io.github.nodyssey.ui.common

import android.os.Build

internal actual val backGestureBlurSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
