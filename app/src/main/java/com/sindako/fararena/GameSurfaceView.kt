package com.sindako.fararena

import android.content.Context
import android.opengl.GLSurfaceView

class GameSurfaceView(
    context: Context,
    renderer: GameRenderer
) : GLSurfaceView(context) {

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }
}
