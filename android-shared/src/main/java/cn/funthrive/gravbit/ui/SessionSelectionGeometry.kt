package cn.funthrive.gravbit.ui

internal object SessionSelectionGeometry {
    fun visibleCircleY(
        rowTopY: Float,
        rowBottomY: Float,
        viewportTopY: Float,
        viewportBottomY: Float,
    ): Float? {
        if (viewportBottomY - viewportTopY < 1f) return null
        if (rowBottomY <= viewportTopY || rowTopY >= viewportBottomY) return null
        val rowCenterY = rowTopY + (rowBottomY - rowTopY) / 2f
        return rowCenterY.coerceIn(viewportTopY, viewportBottomY - 1f)
    }
}

internal object SelectionMenuGeometry {
    fun menuY(
        selTop: Float,
        selBottom: Float,
        menuHeight: Float,
        gap: Float,
        pageTop: Float,
        screenBottom: Float,
        lineHeight: Float,
    ): Float {
        val above = selTop - menuHeight - gap
        if (above >= pageTop) return above
        val below = selBottom + gap
        if (below + menuHeight <= screenBottom) return below
        return (pageTop + lineHeight).coerceAtMost((screenBottom - menuHeight).coerceAtLeast(pageTop))
    }
}
