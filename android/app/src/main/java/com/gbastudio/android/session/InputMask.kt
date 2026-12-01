package com.gbastudio.android.session

/**
 * Portable button bits. The order is part of the JNI contract with
 * core/gba_core.cpp and must not change.
 */
object InputMask {
    const val A = 1 shl 0
    const val B = 1 shl 1
    const val SELECT = 1 shl 2
    const val START = 1 shl 3
    const val RIGHT = 1 shl 4
    const val LEFT = 1 shl 5
    const val UP = 1 shl 6
    const val DOWN = 1 shl 7
    const val R = 1 shl 8
    const val L = 1 shl 9

    /** Digital directions that must cancel each other out. */
    private const val HORIZONTAL = RIGHT or LEFT
    private const val VERTICAL = UP or DOWN

    fun isEmpty(mask: Int): Boolean = mask == 0

    /**
     * Collapses opposite directions to neutral on each axis. Pressing left and
     * right at once must not register as a diagonal.
     */
    fun normalize(mask: Int): Int {
        var result = mask
        if ((result and HORIZONTAL) == HORIZONTAL) result = result and HORIZONTAL.inv()
        if ((result and VERTICAL) == VERTICAL) result = result and VERTICAL.inv()
        return result
    }
}
