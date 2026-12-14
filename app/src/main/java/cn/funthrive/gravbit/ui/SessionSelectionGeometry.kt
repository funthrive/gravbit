package cn.funthrive.gravbit.ui

internal object SessionSelectionGeometry {
    fun circleY(rowContentTopY: Float, viewportTopY: Float): Float = maxOf(rowContentTopY, viewportTopY)

    fun visibleCircleY(
        rowTopY: Float,
        rowContentTopY: Float,
        rowBottomY: Float,
        viewportTopY: Float,
        viewportBottomY: Float,
    ): Float? {
        if (viewportBottomY - viewportTopY < 1f) return null
        if (rowBottomY <= viewportTopY || rowTopY >= viewportBottomY) return null
        val clamped = circleY(rowContentTopY, viewportTopY)
        // 行尾内边距也可能只露出 1px；此时首行已越过视口，仍保留圆框并钉在最后可见像素。
        return clamped.coerceAtMost(viewportBottomY - 1f)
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

internal class SessionRowMetrics {
    var layoutTop = 0f
    var layoutScroll = 0f
    var layoutPull = 0f
    var layoutContentTop = 0f
}
