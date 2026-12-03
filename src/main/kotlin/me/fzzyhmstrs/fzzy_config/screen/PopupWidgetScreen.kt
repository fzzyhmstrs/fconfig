/*
* Copyright (c) 2024 Fzzyhmstrs
*
* This file is part of Fzzy Config, a mod made for minecraft; as such it falls under the license of Fzzy Config.
*
* Fzzy Config is free software provided under the terms of the Timefall Development License - Modified (TDL-M).
* You should have received a copy of the TDL-M with this software.
* If you did not, see <https://github.com/fzzyhmstrs/Timefall-Development-Licence-Modified>.
* */

package me.fzzyhmstrs.fzzy_config.screen

import me.fzzyhmstrs.fzzy_config.nullCast
import me.fzzyhmstrs.fzzy_config.screen.internal.SuggestionWindow
import me.fzzyhmstrs.fzzy_config.screen.widget.PopupWidget
import net.minecraft.client.Minecraft
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.client.input.KeyEvent
import net.minecraft.network.chat.Component
import org.jetbrains.annotations.ApiStatus.Internal
import java.util.*

/**
 * A base screen that supports popup widgets. See [PopupParentElement] for documentation on underlying implementations.
 *
 * To add and remove popups from this screen, call [PopupWidget.push] and [PopupWidget.pop]
 *
 * For most intents and purposes, treat this screen like a standard [Screen], with a couple caveats:
 * - Make sure to call super on [resize], [render], and [keyPressed] otherwise popup functionality will break
 * - call super.render AFTER any custom rendering, or popups may appear improperly below custom elements
 * - call super.keyPressed BEFORE custom key presses, otherwise clicks may improperly propagate through popups to elements underneath them
 * @param title Text, the screen title
 * @see PopupParentElement
 * @see PopupWidget.Api
 * @author fzzyhmstrs
 * @since 0.2.0, made render final and added renderContents 0.6.0
 */
//client
open class PopupWidgetScreen(title: Component) : Screen(title), PopupParentElement {

    override val popupWidgets: LinkedList<PopupWidget> = LinkedList()
    override var justClosedWidget: Boolean = false
    override var lastSelected: GuiEventListener? = null
    protected var hoveredElement: GuiEventListener? = null

    override var suggestionWindow: SuggestionWindow? = null

    @Internal
    override fun blurElements() {
        this.clearFocus()
    }

    @Internal
    override fun initPopup(widget: PopupWidget) {
        widget.position(width, height)
    }

    protected open fun initPopup() {
        popupWidgets.descendingIterator().forEach {
            it.position(width, height)
        }
    }

    override fun resetHover(mouseX: Double, mouseY: Double) {
        hoveredElement = if (popupWidgets.isNotEmpty()) null else children().firstOrNull { it.isMouseOver(mouseX, mouseY) }
        hoveredElement.nullCast<LastSelectable>()?.resetHover(mouseX, mouseY)
    }

    override fun resize(width: Int, height: Int) {
        super.resize(width, height)
        initPopup()
    }

    override fun setFocused(focused: GuiEventListener?) {
        if (this.focused === focused) return
        super<Screen>.setFocused(focused)
    }

    /**
     * Marked final to preserve proper popup ordering and rendering
     * @since 0.6.0
     */
    final override fun extractRenderState(context: GuiGraphicsExtractor) {
        val mouseX = context.mouseX()
        val mouseY = context.mouseY()
        val delta = context.partialTicks()
        hoveredElement = if (popupWidgets.isNotEmpty()) null else children().firstOrNull { it.isMouseOver(mouseX.toDouble(), mouseY.toDouble()) }
        preRender(context, mouseX, mouseY, delta)
        renderContents(context, mouseX, mouseY, delta)
        postRender(context, mouseX, mouseY, delta)
    }

    /**
     * Render call that should be used to render the main contents of a subclass. This is used instead of overriding [render] for proper positioning of the popup stack.
     * @author fzzyhmstrs
     * @since 0.6.0
     */
    open fun renderContents(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        if (popupWidgets.isEmpty())
            super.extractRenderState(context)
        else
            context.extractWithoutMouse { super.extractRenderState(context) }
    }

    @Deprecated("Only for 1.21.6+")
    override fun extractBlurredBackground(context: GuiGraphicsExtractor) {
        //do not apply blur directly here
    }

    override fun keyPressed(input: KeyEvent): Boolean {
        val popupWidget = activeWidget() ?: return super<Screen>.keyPressed(input)
        if (popupWidget.keyPressed(input))
            return true
        if (input.isEscape) {
            setPopup(null)
            return true
        }
        return false
    }

    final override fun mouseClicked(click: MouseButtonEvent, doubled: Boolean): Boolean {
        val popupWidget = activeWidget() ?: return onClick(click, doubled)
        val result = popupWidget.preClick(click.x, click.y, click.button())
        if (result == PopupWidget.ClickResult.PASS) {
            return onClick(click, doubled)
        }
        return super<PopupParentElement>.mouseClicked(click, doubled)
    }

    open fun onClick(click: MouseButtonEvent, doubled: Boolean): Boolean {
        return super<PopupParentElement>.mouseClicked(click, doubled)
    }

    override fun updateNarrationState(messageBuilder: NarrationElementOutput) {
        activeWidget()?.updateNarration(messageBuilder) ?: super.updateNarrationState(messageBuilder)
    }


}