package com.russoviller.cryogenic.game.horizon

import com.russoviller.inputmap.keycodes.LwjglGlfwKeycode
import org.junit.Assert.assertEquals
import org.junit.Test

class HorizonInputMapperTest {

    @Test
    fun mapsCoreMovementAndGameplayKeys() {
        assertEquals(LwjglGlfwKeycode.GLFW_KEY_W.toInt(), HorizonInputMapper.glfwKeyToWireId(LwjglGlfwKeycode.GLFW_KEY_W.toInt()))
        assertEquals(LwjglGlfwKeycode.GLFW_KEY_A.toInt(), HorizonInputMapper.glfwKeyToWireId(LwjglGlfwKeycode.GLFW_KEY_A.toInt()))
        assertEquals(LwjglGlfwKeycode.GLFW_KEY_S.toInt(), HorizonInputMapper.glfwKeyToWireId(LwjglGlfwKeycode.GLFW_KEY_S.toInt()))
        assertEquals(LwjglGlfwKeycode.GLFW_KEY_D.toInt(), HorizonInputMapper.glfwKeyToWireId(LwjglGlfwKeycode.GLFW_KEY_D.toInt()))
        assertEquals(LwjglGlfwKeycode.GLFW_KEY_SPACE.toInt(), HorizonInputMapper.glfwKeyToWireId(LwjglGlfwKeycode.GLFW_KEY_SPACE.toInt()))
        assertEquals(LwjglGlfwKeycode.GLFW_KEY_ESCAPE.toInt(), HorizonInputMapper.glfwKeyToWireId(LwjglGlfwKeycode.GLFW_KEY_ESCAPE.toInt()))
        assertEquals(LwjglGlfwKeycode.GLFW_KEY_LEFT_SHIFT.toInt(), HorizonInputMapper.glfwKeyToWireId(LwjglGlfwKeycode.GLFW_KEY_LEFT_SHIFT.toInt()))
        assertEquals(LwjglGlfwKeycode.GLFW_KEY_F3.toInt(), HorizonInputMapper.glfwKeyToWireId(LwjglGlfwKeycode.GLFW_KEY_F3.toInt()))
        assertEquals(LwjglGlfwKeycode.GLFW_KEY_E.toInt(), HorizonInputMapper.glfwKeyToWireId(LwjglGlfwKeycode.GLFW_KEY_E.toInt()))
    }

    @Test
    fun normalizesLowercaseLettersAndRejectsNegativeCodes() {
        assertEquals(LwjglGlfwKeycode.GLFW_KEY_W.toInt(), HorizonInputMapper.glfwKeyToWireId('w'.code))
        assertEquals(LwjglGlfwKeycode.GLFW_KEY_Q.toInt(), HorizonInputMapper.glfwKeyToWireId('q'.code))
        assertEquals(0, HorizonInputMapper.glfwKeyToWireId(-1))
        assertEquals(0, HorizonInputMapper.glfwKeyToWireId(99999))
    }

    @Test
    fun mapsMouseButtonsAndSanitizesAxes() {
        assertEquals(HorizonInputMapper.WIRE_MOUSE_LEFT, HorizonInputMapper.glfwMouseToWireButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_LEFT.toInt()))
        assertEquals(HorizonInputMapper.WIRE_MOUSE_RIGHT, HorizonInputMapper.glfwMouseToWireButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_RIGHT.toInt()))
        assertEquals(HorizonInputMapper.WIRE_MOUSE_MIDDLE, HorizonInputMapper.glfwMouseToWireButton(LwjglGlfwKeycode.GLFW_MOUSE_BUTTON_MIDDLE.toInt()))

        assertEquals(0f, HorizonInputMapper.sanitizeAxis(Float.NaN), 0f)
        assertEquals(0f, HorizonInputMapper.sanitizeAxis(Float.POSITIVE_INFINITY), 0f)
        assertEquals(12.5f, HorizonInputMapper.sanitizeAxis(12.5f), 0f)

        assertEquals(0.0, HorizonInputMapper.sanitizeScroll(Double.NaN), 0.0)
        assertEquals(1.5, HorizonInputMapper.sanitizeScroll(1.5), 0.0)
    }

    @Test
    fun masksModifierBitsCleanly() {
        val mods = LwjglGlfwKeycode.GLFW_MOD_SHIFT or LwjglGlfwKeycode.GLFW_MOD_CONTROL or 0x1000
        assertEquals(LwjglGlfwKeycode.GLFW_MOD_SHIFT or LwjglGlfwKeycode.GLFW_MOD_CONTROL, HorizonInputMapper.normalizeModifiers(mods))
    }
}
