package jp.hotdrop.orion.model

/** 通常画面で移動できる範囲に対する割合。回転や表示倍率の変更をまたいで共有する。 */
data class AvatarPosition(val x: Float = 1f, val y: Float = 1f) {
    /** 操作欄やキーボードで隠れる分だけ上げる。保存済みの割合は変えない。 */
    fun visibleTop(fullTravel: Float, available: Float): Float {
        return (y * fullTravel).coerceAtMost(available)
    }

    /** 移動範囲がなくなった軸は直前の値を保ち、一時的な縮小で位置を失わない。 */
    fun dropped(left: Float, top: Float, travelX: Float, travelY: Float): AvatarPosition {
        return AvatarPosition(
            x = if (travelX > 0f) (left / travelX).coerceIn(0f, 1f) else x,
            y = if (travelY > 0f) (top / travelY).coerceIn(0f, 1f) else y,
        )
    }
}
