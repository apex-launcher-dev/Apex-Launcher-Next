/*
 * Zalith Launcher 2
 * Copyright (C) 2025-2026 MovTery <movtery228@qq.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.russoviller.cryogenic.ui.theme

import androidx.compose.ui.graphics.Color

data class ColorTheme(
    val embermire: Color,
    val velvetRose: Color,
    val mistwave: Color,
    val glacier: Color,
    val verdantField: Color,
    val urbanAsh: Color,
    val verdantDawn: Color
)

enum class ColorThemeType {
    DYNAMIC,
    /** Apex default theme: neutral Charcoal surfaces with Crimson Red accents */
    APEX_CRIMSON,
    CRYOGENIC,
    /** Maçã (substitui o antigo Grafite) */
    APPLE,
    VOLCANIC,
    MARINE,
    /** Sorvete (substitui o antigo Galáxia; o nome interno fica para manter a escolha salva) */
    GALAXY,
    VERDEJANTE,
    DESERT,
    /** Chocolate: marrom de chocolate ao leite/amargo com creme */
    CHOCOLATE,
    GOLD,
    /** Amor (antigo Sakura; o nome interno fica para manter a escolha salva) */
    SAKURA,
    /** Lua de Sangue: vermelho de sangue quase preto */
    BLOOD_MOON,
    /** Veneno: roxo/violeta de veneno, da predefinição enviada pelo RussoViller */
    VENOM,
    SILVER,
    CUSTOM
}
