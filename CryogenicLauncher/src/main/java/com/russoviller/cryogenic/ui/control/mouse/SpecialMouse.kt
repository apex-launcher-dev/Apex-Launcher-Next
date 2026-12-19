package com.russoviller.cryogenic.ui.control.mouse

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.russoviller.cryogenic.setting.AllSettings
import com.russoviller.cryogenic.setting.enums.MouseControlMode

/**
 * "Mouse especial" (o SPECIAL_MOUSE do Zalith 1 / PojavLauncher): um botão do HUD que liga e desliga
 * o mouse virtual dentro do jogo.
 * - Ligado: o ponteiro aparece e o dedo arrasta o mouse (modo deslizar, como um touchpad).
 * - Desligado: o ponteiro some e o toque clica direto onde você encostar (modo clique).
 */
object SpecialMouse {
    /** Ponteiro escondido pelo botão (vale até fechar o jogo). */
    var hidden by mutableStateOf(false)
        private set

    fun toggle() {
        val showing = !hidden && AllSettings.mouseControlMode.getValue() == MouseControlMode.SLIDE
        if (showing) {
            hidden = true
            AllSettings.mouseControlMode.save(MouseControlMode.CLICK)
        } else {
            hidden = false
            AllSettings.mouseControlMode.save(MouseControlMode.SLIDE)
        }
    }
}
