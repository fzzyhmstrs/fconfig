/*
* Copyright (c) 2024 Fzzyhmstrs
*
* This file is part of Fzzy Config, a mod made for minecraft; as such it falls under the license of Fzzy Config.
*
* Fzzy Config is free software provided under the terms of the Timefall Development License - Modified (TDL-M).
* You should have received a copy of the TDL-M with this software.
* If you did not, see <https://github.com/fzzyhmstrs/Timefall-Development-Licence-Modified>.
* */

package me.fzzyhmstrs.fzzy_config.screen.widget

import com.mojang.blaze3d.platform.InputConstants
import me.fzzyhmstrs.fzzy_config.FC
import me.fzzyhmstrs.fzzy_config.fcId
import me.fzzyhmstrs.fzzy_config.nullCast
import me.fzzyhmstrs.fzzy_config.screen.*
import me.fzzyhmstrs.fzzy_config.screen.widget.PopupWidget.*
import me.fzzyhmstrs.fzzy_config.screen.widget.custom.CustomButtonWidget
import me.fzzyhmstrs.fzzy_config.screen.widget.internal.DividerWidget
import me.fzzyhmstrs.fzzy_config.util.FcText.lit
import me.fzzyhmstrs.fzzy_config.util.PortingUtils.isShiftDown
import me.fzzyhmstrs.fzzy_config.util.RenderUtil.drawNineSlice
import me.fzzyhmstrs.fzzy_config.util.RenderUtil.renderBlur
import me.fzzyhmstrs.fzzy_config.util.TriState
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.*
import net.minecraft.client.gui.navigation.FocusNavigationEvent
import net.minecraft.client.gui.navigation.FocusNavigationEvent.ArrowNavigation
import net.minecraft.client.gui.ComponentPath
import net.minecraft.client.gui.components.AbstractStringWidget
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.Renderable
import net.minecraft.client.gui.components.StringWidget
import net.minecraft.client.gui.components.events.ContainerEventHandler
import net.minecraft.client.gui.components.events.GuiEventListener
import net.minecraft.client.gui.layouts.LayoutElement
import net.minecraft.client.gui.narration.NarratableEntry
import net.minecraft.client.gui.navigation.ScreenDirection
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.client.gui.narration.NarratedElementType
import net.minecraft.client.gui.narration.NarrationSupplier
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import java.util.*
import java.util.function.*
import java.util.function.Function
import kotlin.math.max
import kotlin.math.min

/**
 * A widget comprised of a collection of child elements that "Pops up" onto screens that implement [me.fzzyhmstrs.fzzy_config.screen.PopupParentElement]
 *
 * Multiple popups can stack onto PopupParentElements. They display last-added in front, first added in back, and are removed in reverse of the order they were added (First In Last Out)
 * @see Builder
 * @author fzzyhmstrs
 * @since 0.2.0, incorporates [LayoutWidget] as of 0.6.0
 */
//client
class PopupWidget
    private constructor(
        private var message: Component,
        private var width: Int,
        private var height: Int,
        private val context: Context)
    :
    ContainerEventHandler,
    NarrationSupplier,
    Renderable,
    SuggestionWindowListener
{

    var x: Int = 0
    var y: Int = 0
    private var focused: GuiEventListener? = null
    private var focusedSelectable: NarratableEntry? = null
    private var dragging = false
    private var suggestionWindowElement: GuiEventListener? = null

    init {
        for (child in context.children) {
            if (child is SuggestionWindowProvider)
                child.addListener(this)
        }
    }

    override fun setSuggestionWindowElement(element: GuiEventListener?) {
        this.suggestionWindowElement
    }

    fun onClose() {
        this.context.onClose.run()
    }

    fun afterClose() {
        this.context.afterClose.run()
    }

    fun closesOnMissedClick(): TriState {
        return context.closeOnOutOfBounds
    }

     fun blur() {
        val guiNavigationPath = this.currentFocusPath
        guiNavigationPath?.applyFocus(false)
    }

    fun position(screenWidth: Int, screenHeight: Int) {
        val dims = context.layoutDimensions.get()
        val w = min(screenWidth, dims.first)
        val h = min(screenHeight, dims.second)

        this.width = context.widthFunction.apply(screenWidth, w)
        this.height = context.heightFunction.apply(screenHeight, h)
        this.x = context.positionX.apply(screenWidth, this.width) //screenWidth/2 - width/2
        this.y = context.positionY.apply(screenHeight, this.height) //screenHeight/2 - height/2
        context.positioner.position(this.x, this.y, this.width, this.height)
        for (el in context.children) {
            if (el is RepositioningWidget) {
                el.onReposition()
            }
        }
    }

    override fun children(): List<GuiEventListener> {
        return context.children
    }

    fun blurs(): Boolean {
        return context.blurBackground
    }

    override fun extractRenderState(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        if (this.context.blurBackground) {
            renderBlur(context, x.toFloat(), y.toFloat(), delta)
        }
        if (this.context.drawAreas.isEmpty()) {
            context.drawNineSlice(this.context.background, x, y, width, height)
        } else {
            for (area in this.context.drawAreas) {
                context.drawNineSlice(this.context.background, area.x, area.y, area.width, area.height)
            }
        }
        for (drawable in this.context.drawables) {
            drawable.extractRenderState(context, mouseX, mouseY, delta)
        }
    }

    override fun mouseClicked(click: MouseButtonEvent, doubled: Boolean): Boolean {
        return suggestionWindowElement?.mouseClicked(click, doubled)?.takeIf { it } ?: super.mouseClicked(click, doubled).takeIf { it } ?: isMouseOver(click.x, click.y)
    }

    fun preClick(mouseX: Double, mouseY: Double, button: Int): ClickResult {
        return context.onClick.onClick(mouseX, mouseY, isMouseOver(mouseX, mouseY), button)
    }

    override fun mouseReleased(click: MouseButtonEvent): Boolean {
        return suggestionWindowElement?.mouseReleased(click) ?: super.mouseReleased(click)
    }

    override fun isMouseOver(mouseX: Double, mouseY: Double): Boolean {
        return mouseX >= x.toDouble() && mouseY >= y.toDouble() && mouseX < (x + width).toDouble() && mouseY < (y + height).toDouble()
    }

    override fun mouseDragged(click: MouseButtonEvent, offsetX: Double, offsetY: Double): Boolean {
        return suggestionWindowElement?.mouseDragged(click, offsetX, offsetY) ?: super.mouseDragged(click, offsetX, offsetY)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, horizontalAmount: Double, verticalAmount: Double): Boolean {
        return suggestionWindowElement?.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount) ?: super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount)
    }

    override fun keyPressed(input: KeyEvent): Boolean {
        if (suggestionWindowElement?.keyPressed(input) ?: super.keyPressed(input)) {
            return true
        }
        val guiNavigation: FocusNavigationEvent? = when(input.input()) {
            InputConstants.KEY_LEFT -> getArrowNavigation(ScreenDirection.LEFT)
            InputConstants.KEY_RIGHT -> getArrowNavigation(ScreenDirection.RIGHT)
            InputConstants.KEY_UP -> getArrowNavigation(ScreenDirection.UP)
            InputConstants.KEY_DOWN -> getArrowNavigation(ScreenDirection.DOWN)
            InputConstants.KEY_TAB ->  getTabNavigation()
            else -> null
        }
        if(guiNavigation != null) {
            var guiNavigationPath = super.nextFocusPath(guiNavigation)
            if (guiNavigationPath == null && guiNavigation is FocusNavigationEvent.TabNavigation) {
                blur()
                guiNavigationPath = super.nextFocusPath(guiNavigation)
            }
            if (guiNavigationPath != null) {
                this.switchFocus(guiNavigationPath)
            }
        }
        return false
    }

    private fun getTabNavigation(): FocusNavigationEvent.TabNavigation {
        val bl = !isShiftDown()
        return FocusNavigationEvent.TabNavigation(bl)
    }
    private fun getArrowNavigation(direction: ScreenDirection): ArrowNavigation {
        return ArrowNavigation(direction)
    }
    private fun switchFocus(path: ComponentPath) {
        blur()
        path.applyFocus(true)
    }

    private fun trySetFocused(focused: GuiEventListener) {
        if (!children().contains(focused)) return
        setFocused(focused)
    }

    override fun setFocused(focused: GuiEventListener?) {
        if (this.focused == focused) return
        context.onSwitchFocus.accept(focused)
        this.focused?.let { it.isFocused = false }
        focused?.let { it.isFocused = true }
        this.focused = focused
    }

    override fun setFocused(focused: Boolean) {
    }

    override fun isFocused(): Boolean {
        return getFocused() != null
    }

    override fun isDragging(): Boolean {
        return dragging
    }

    override fun setDragging(dragging: Boolean) {
        this.dragging = dragging
    }

    override fun getFocused(): GuiEventListener? {
        return focused
    }

    override fun updateNarration(builder: NarrationElementOutput) {
        builder.add(NarratedElementType.TITLE, message)
        val list: List<NarratableEntry> = this.context.selectables.filter { it.isActive }
        val selectedElementNarrationData = Screen.findNarratableWidget(list, focusedSelectable, builder.narrationTrigger())
        if (selectedElementNarrationData != null) {
            if (selectedElementNarrationData.priority.isTerminal) {
                focusedSelectable = selectedElementNarrationData.entry
            }
            if (list.size > 1) {
                builder.add(NarratedElementType.POSITION, Component.translatable("narrator.position.object_list", selectedElementNarrationData.index + 1, list.size))
                if (selectedElementNarrationData.priority.isTerminal) {
                    builder.add(NarratedElementType.USAGE, Component.translatable("narration.component_list.usage"))
                }
            }
            selectedElementNarrationData.entry.updateNarration(builder.nest())
        }
    }

    /**
     * API for PopupWidgets. Add, remove, and interact with popups here.
     * @author fzzyhmstrs
     * @since 0.2.0
     */
    companion object Api {
        /**
         * Sets a [PopupWidget] to the current screen on the next tick, if the current screen is a [me.fzzyhmstrs.fzzy_config.screen.PopupWidgetScreen]
         * @param popup [PopupWidget] or null. If null, the widget will be cleared, otherwise the current widget will be set to the passed one.
         * @author fzzyhmstrs
         * @since 0.2.0, added mouse overloads 0.6.0
         */
        @JvmOverloads
        fun push(popup: PopupWidget?, mouseX: Double? = null, mouseY: Double? = null) {
            Minecraft.getInstance().gui.screen()?.nullCast<PopupParentElement>()?.setPopup(popup, mouseX, mouseY)
        }

        /**
         * Removes the top widget from the current [me.fzzyhmstrs.fzzy_config.screen.PopupWidgetScreen] widget stack, if any. Pops the popup on the next tick.
         *
         * The closed widget will have its [PopupWidget.onClose] method called
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        fun pop() {
            push(null)
        }

        /**
         * Removes the top widget from the current [me.fzzyhmstrs.fzzy_config.screen.PopupWidgetScreen] widget stack, if any
         *
         * The closed widget will have its [PopupWidget.onClose] method called
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        fun pop(mouseX: Double, mouseY: Double) {
            push(null, mouseX, mouseY)
        }

        /**
         * Sets a [PopupWidget] to the current screen immediately, if the current screen is a [me.fzzyhmstrs.fzzy_config.screen.PopupWidgetScreen]
         * @param popup [PopupWidget] or null. If null, the widget will be cleared, otherwise the current widget will be set to the passed one.
         * @author fzzyhmstrs
         * @since 0.2.0, added mouse overloads 0.6.0
         */
        @JvmOverloads
        fun pushImmediate(popup: PopupWidget?, mouseX: Double? = null, mouseY: Double? = null) {
            Minecraft.getInstance().gui.screen()?.nullCast<PopupParentElement>()?.setPopupImmediate(popup, mouseX, mouseY)
        }

        /**
         * Removes the top widget from the current [me.fzzyhmstrs.fzzy_config.screen.PopupWidgetScreen] widget stack, if any, immediately, rather than on the next tick.
         *
         * The closed widget will have its [PopupWidget.onClose] method called
         * @author fzzyhmstrs
         * @since 0.6.6
         */
        fun popImmediate() {
            PopupController.pop()
        }

        /**
         * Provides an element for the current popup widget to focus on.
         *
         * Must be an existing child of the [PopupWidget] for focusing to succeed
         * @param element [Element] the element to focus on
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        fun focusElement(element: GuiEventListener) {
            (Minecraft.getInstance().gui.screen() as? PopupWidgetScreen)?.popupWidgets?.peek()?.trySetFocused(element)
        }

        /**
         * Provides an element for the current popup widget to focus on.
         *
         * Must be an existing child of the [PopupWidget] for focusing to succeed
         * @param element [Element] the element to focus on
         * @author fzzyhmstrs
         * @since 0.6.6
         */
        fun focusElement(popup: PopupWidget, element: GuiEventListener) {
            popup.trySetFocused(element)
        }
    }

    /**
     * Builds a [PopupWidget] from provided Elements and layout
     *
     * All popups will come with a title widget Top Center of the layout. The next added element will key off this, or to manually layout off of it, use "title" as the element parent
     * @param title [Text] - the header title shown at the top of the popup
     * @param spacingW Int, optional - Defines the default horizontal padding between elements. Defaults to 4
     * @param spacingH Int, optional - Defines the default vertical padding between elements. Defaults to using the value from spacingW
     * @sample me.fzzyhmstrs.fzzy_config.examples.PopupWidgetExamples.popupExample
     * @author fzzyhmstrs
     * @since 0.2.0
     */
    @Suppress("UNUSED")
    //client
    class Builder @JvmOverloads constructor(private val title: Component, spacingW: Int = 4, spacingH: Int = spacingW) {

        private val baseLayoutWidget = LayoutWidget.builder().spacingW(spacingW).spacingH(spacingH).build()
        private var positionX: BiFunction<Int, Int, Int> = BiFunction { sw, w -> sw/2 - w/2 }
        private var positionY: BiFunction<Int, Int, Int> = BiFunction { sw, w -> sw/2 - w/2 }
        private var widthFunction: BiFunction<Int, Int, Int> = BiFunction { _, w -> w }
        private var heightFunction: BiFunction<Int, Int, Int> = BiFunction { _, h -> h }
        private val layouts: Deque<LayoutWidget> = java.util.ArrayDeque<LayoutWidget>(1).also { it.add(baseLayoutWidget) }
        private val poppedLayouts: MutableList<LayoutWidget> = mutableListOf()

        private var onClose = Runnable { }
        private var afterClose = Runnable { }
        private var onClick: MouseClickResult = MouseClickResult { _, _, _, _ -> ClickResult.USE }
        private var onSwitchFocus: Consumer<GuiEventListener?> = Consumer { _ -> }
        private var blurBackground = true
        private var closeOnOutOfBounds = TriState.DEFAULT
        private var background = "widget/popup/background".fcId()
        private var additionalTitleNarration: MutableList<Component> = mutableListOf()

        private val titleElement: StringWidget

        init {
            val tw = StringWidget(title, Minecraft.getInstance().font)
            if (spacingH < 4) {
                tw.height += ((4 - spacingH) * 2)
            }
            titleElement = tw

            layoutWidget.add("title", tw, LayoutWidget.Position.ALIGN_CENTER)
        }

        private val layoutWidget: LayoutWidget
            get() {
                return layouts.peek()
            }

        /**
         * Adds an element with custom vertical and horizontal padding, keyed off a manually defined parent element.
         *
         * NOTE: "element" here refers to a piece of a PopupWidget layout. "Elements" do NOT necessarily have to be minecraft [Element]
         * @param E - Any subclass of [Widget]
         * @param id String - the id of this element, used when an element refers to this one as a parent
         * @param element E - the widget
         * @param parent String - the id of the parent to key layout of this new element off of.
         * @param spacingW Int - the custom horizontal padding
         * @param spacingH Int - the custom vertical padding
         * @param positions vararg [LayoutWidget.Position] - defines the layout arrangement of this element compared to its parent. See the doc for Position for details.
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0, deprecated 0.6.0 & scheduled for removal 0.8.0 (missed removal 0.7.0)
         */
        @Deprecated("Use 'add' and 'push/popSpacing' instead")
        fun <E> addElementSpacedBoth(id: String, element: E, parent: String, spacingW: Int, spacingH: Int, vararg positions: LayoutWidget.Position): Builder where E: LayoutElement {
            layoutWidget.pushSpacing({ _ -> spacingW }, { _ -> spacingH })
            layoutWidget.add(id, element, parent, *positions)
            layoutWidget.popSpacing()
            return this
        }
        /**
         * Adds an element with custom horizontal padding, keyed off a manually defined parent element.
         *
         * NOTE: "element" here refers to a piece of a PopupWidget layout. "Elements" do NOT necessarily have to be minecraft [Element]
         * @param E - Any subclass of [Widget]
         * @param id String - the id of this element, used when an element refers to this one as a parent
         * @param element E - the widget
         * @param parent String - the id of the parent to key layout of this new element off of.
         * @param spacingW Int - the custom horizontal padding
         * @param positions vararg [LayoutWidget.Position] - defines the layout arrangement of this element compared to its parent. See the doc for Position for details.
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0, deprecated 0.6.0 & scheduled for removal 0.8.0 (missed removal 0.7.0)
         */
        @Deprecated("Use 'add' and 'push/popSpacing' instead")
        fun <E> addElementSpacedW(id: String, element: E, parent: String, spacingW: Int, vararg positions: LayoutWidget.Position): Builder where E: LayoutElement {
            layoutWidget.pushSpacing({ _ -> spacingW }, UnaryOperator.identity())
            layoutWidget.add(id, element, parent, *positions)
            layoutWidget.popSpacing()
            return this
        }
        /**
         * Adds an element with custom vertical padding, keyed off a manually defined parent element.
         *
         * NOTE: "element" here refers to a piece of a PopupWidget layout. "Elements" do NOT necessarily have to be minecraft [Element]
         * @param E - Any subclass of [Widget]
         * @param id String - the id of this element, used when an element refers to this one as a parent
         * @param element E - the widget
         * @param parent String - the id of the parent to key layout of this new element off of.
         * @param spacingH Int - the custom vertical padding
         * @param positions vararg [LayoutWidget.Position] - defines the layout arrangement of this element compared to its parent. See the doc for Position for details.
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0, deprecated 0.6.0 & scheduled for removal 0.8.0 (missed removal 0.7.0)
         */
        @Deprecated("Use 'add' and 'push/popSpacing' instead")
        fun <E> addElementSpacedH(id: String, element: E, parent: String, spacingH: Int, vararg positions: LayoutWidget.Position): Builder where E: LayoutElement {
            layoutWidget.pushSpacing(UnaryOperator.identity()) { _ -> spacingH }
            layoutWidget.add(id, element, parent, *positions)
            layoutWidget.popSpacing()
            return this
        }
        /**
         * Adds an element with custom vertical and horizontal padding, automatically keyed off the last added element (or "title" if this is the first added element)
         *
         * NOTE: "element" here refers to a piece of a PopupWidget layout. "Elements" do NOT necessarily have to be minecraft [Element]
         * @param E - Any subclass of [Widget]
         * @param id String - the id of this element, used when an element refers to this one as a parent
         * @param element E - the widget
         * @param spacingW Int - the custom horizontal padding
         * @param spacingH Int - the custom vertical padding
         * @param positions vararg [LayoutWidget.Position] - defines the layout arrangement of this element compared to its parent. See the doc for Position for details.
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0, deprecated 0.6.0 & scheduled for removal 0.8.0 (missed removal 0.7.0)
         */
        @Deprecated("Use 'add' and 'push/popSpacing' instead")
        fun <E> addElementSpacedBoth(id: String, element: E, spacingW: Int, spacingH: Int, vararg positions: LayoutWidget.Position): Builder where E: LayoutElement {
            layoutWidget.pushSpacing({ _ -> spacingW }, { _ -> spacingH })
            layoutWidget.add(id, element, *positions)
            layoutWidget.popSpacing()
            return this
        }
        /**
         * Adds an element with custom horizontal padding, automatically keyed off the last added element (or "title" if this is the first added element)
         *
         * NOTE: "element" here refers to a piece of a PopupWidget layout. "Elements" do NOT necessarily have to be minecraft [Element]
         * @param E - Any subclass of [Widget]
         * @param id String - the id of this element, used when an element refers to this one as a parent
         * @param element E - the widget
         * @param spacingW Int - the custom horizontal padding
         * @param positions vararg [LayoutWidget.Position] - defines the layout arrangement of this element compared to its parent. See the doc for Position for details.
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0, deprecated 0.6.0 & scheduled for removal 0.8.0 (missed removal 0.7.0)
         */
        @Deprecated("Use 'add' and 'push/popSpacing' instead")
        fun <E> addElementSpacedW(id: String, element: E, spacingW: Int, vararg positions: LayoutWidget.Position): Builder where E: LayoutElement {
            layoutWidget.pushSpacing({ _ -> spacingW }, UnaryOperator.identity())
            layoutWidget.add(id, element, *positions)
            layoutWidget.popSpacing()
            return this
        }
        /**
         * Adds an element with custom vertical padding, automatically keyed off the last added element (or "title" if this is the first added element)
         *
         * NOTE: "element" here refers to a piece of a PopupWidget layout. "Elements" do NOT necessarily have to be minecraft [Element]
         * @param E - Any subclass of [Widget]
         * @param id String - the id of this element, used when an element refers to this one as a parent
         * @param element E - the widget
         * @param spacingH Int - the custom vertical padding
         * @param positions vararg [LayoutWidget.Position] - defines the layout arrangement of this element compared to its parent. See the doc for Position for details.
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0, deprecated 0.6.0 & scheduled for removal 0.8.0 (missed removal 0.7.0)
         */
        @Deprecated("Use 'add' and 'push/popSpacing' instead")
        fun <E> addElementSpacedH(id: String, element: E, spacingH: Int, vararg positions: LayoutWidget.Position): Builder where E: LayoutElement {
            layoutWidget.pushSpacing(UnaryOperator.identity()) { _ -> spacingH }
            layoutWidget.add(id, element, *positions)
            layoutWidget.popSpacing()
            return this
        }
        /**
         * Adds an element, keyed off a manually defined parent element. Uses the default padding.
         *
         * NOTE: "element" here refers to a piece of a PopupWidget layout. "Elements" do NOT necessarily have to be minecraft [Element]
         * @param E - Any subclass of [Widget]
         * @param id String - the id of this element, used when an element refers to this one as a parent
         * @param element E - the widget
         * @param parent String - the id of the parent to key layout of this new element off of.
         * @param positions vararg [LayoutWidget.Position] - defines the layout arrangement of this element compared to its parent. See the doc for Position for details.
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        @Deprecated("Use 'add' instead")
        fun <E> addElement(id: String, element: E, parent: String, vararg positions: LayoutWidget.Position): Builder where E: LayoutElement {
            layoutWidget.add(id, element, parent, *positions)
            return this
        }
        /**
         * Adds an element, automatically keyed off the last added element (or "title" if this is the first added element). Uses the default padding.
         *
         * NOTE: "element" here refers to a piece of a PopupWidget layout. "Elements" do NOT necessarily have to be minecraft [Element]
         * @param E - Any subclass of [Widget]
         * @param id String - the id of this element, used when an element refers to this one as a parent
         * @param element E - the widget
         * @param positions vararg [LayoutWidget.Position] - defines the layout arrangement of this element compared to its parent. See the doc for Position for details.
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        @Deprecated("Use 'add' instead")
        fun <E> addElement(id: String, element: E, vararg positions: LayoutWidget.Position): Builder where E: LayoutElement {
            layoutWidget.add(id, element, *positions)
            return this
        }
        /**
         * Adds an element, keyed off a manually defined parent element. Uses the default padding.
         *
         * NOTE: "element" here refers to a piece of a PopupWidget layout. "Elements" do NOT necessarily have to be minecraft [Element]
         * @param E - Any subclass of [Widget]
         * @param id String - the id of this element, used when an element refers to this one as a parent
         * @param element E - the widget
         * @param parent String - the id of the parent to key layout of this new element off of.
         * @param positions vararg [LayoutWidget.Position] - defines the layout arrangement of this element compared to its parent. See the doc for Position for details.
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.6.0
         */
        fun <E> add(id: String, element: E, parent: String, vararg positions: LayoutWidget.Position): Builder where E: LayoutElement {
            layoutWidget.add(id, element, parent, *positions)
            return this
        }
        /**
         * Adds an element, automatically keyed off the last added element (or "title" if this is the first added element). Uses the default padding.
         *
         * NOTE: "element" here refers to a piece of a PopupWidget layout. "Elements" do NOT necessarily have to be minecraft [Element]
         * @param E - Any subclass of [Widget]
         * @param id String - the id of this element, used when an element refers to this one as a parent
         * @param element E - the widget
         * @param positions vararg [LayoutWidget.Position] - defines the layout arrangement of this element compared to its parent. See the doc for Position for details.
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.6.0
         */
        fun <E> add(id: String, element: E, vararg positions: LayoutWidget.Position): Builder where E: LayoutElement {
            layoutWidget.add(id, element, *positions)
            return this
        }

        /**
         * Push a custom element spacing to this widgets spacing stack. any elements added after this push will be spaced using the top h/w spacing on that stack, or the default spacing provided in the widget constructor if no custom spacing exists on the stack
         * @param w [UnaryOperator] that passes the current horizontal spacing (top of the stack) and returns what the new spacing should be
         * @param h [UnaryOperator] that passes the current vertival spacing (top of the stack) and returns what the new spacing should be
         * @return this widget
         * @author fzzyhmstrs
         * @since 0.6.0
         */
        fun pushSpacing(w: UnaryOperator<Int>, h: UnaryOperator<Int>): Builder {
            layoutWidget.pushSpacing(w, h)
            return this
        }

        /**
         * Pops a set of custom spacing off this widgets spacing stack. If all custom spacings are popped, will revert to the default spacing provided in the constructor
         * @return this widget
         * @author fzzyhmstrs
         * @since 0.6.0
         */
        fun popSpacing(): Builder {
            layoutWidget.popSpacing()
            return this
        }

        /**
         * Pushes a new LayoutWidget builder to this builders layout stack. This child layout will appear as a "sub-pane" next to the main popup in the direction specified.
         *
         * This child will add to the overall dimensions of the popup and will affect the positioning of the "group"
         *
         * **Remember to call [popChildLayout] for every push!**
         * @see popChildLayout
         * @author fzzyhmstrs
         * @since 0.7.2
         */
        fun pushChildLayout(position: ChildPosition, operation: UnaryOperator<LayoutWidget.Builder> = UnaryOperator.identity()): Builder {
            val newX = position.position.getChildXPos(baseLayoutWidget)
            val newY = position.position.getChildYPos(baseLayoutWidget)
            layouts.push(LayoutWidget.builder().copyMarginsFrom(baseLayoutWidget).x(newX).y(newY).let { operation.apply(it) }.build())
            return this
        }

        /**
         * Pops a child Layout builder off this builders layout stack. Call this for every [pushChildLayout] called.
         * @see pushChildLayout
         * @author fzzyhmstrs
         * @since 0.7.2
         */
        fun popChildLayout(): Builder {
            if (layouts.size > 1) {
                poppedLayouts.add(layouts.pop())
            }
            return this
        }

        /**
         * Adds a horizontal divider below the last element, or defined parent
         *
         * The divider automatically uses the layout BELOW, ALIGN_JUSTIFY_WEAK
         * @param parent String?, optional - default value is null. If parent isn't null, the divider will be keyed off the defined parent
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        @JvmOverloads
        fun addDivider(parent: String? = null): Builder {
            val trueParent = parent ?: layoutWidget.lastElement()
            add("divider_for_$trueParent", DividerWidget(10), trueParent, LayoutWidget.Position.BELOW, LayoutWidget.Position.ALIGN_JUSTIFY_WEAK)
            return this
        }
        /**
         * Adds a "Done" button below the previously added element, or below the defined parent
         *
         * The button automatically uses the layout BELOW, ALIGN_JUSTIFY_WEAK
         * @param pressAction [ButtonWidget.PressAction] - defines the buttons action when clicked
         * @param parent String, optional. defines the parent element for this button. by default (null), will be the previously added element.
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        @Deprecated("Use addDoneWidget instead")
        @JvmOverloads
        fun addDoneButton(pressAction: Button.OnPress = Button.OnPress { pop() }, parent: String? = null, spacingH: Int = 4): Builder {
            val bw = Button.builder(CommonComponents.GUI_DONE, pressAction).build()
            val trueParent = parent ?: layoutWidget.lastElement()
            layoutWidget.pushSpacing(UnaryOperator.identity()) { _ -> spacingH }
            add("done_for_$trueParent",
            CustomButtonWidget.builder(CommonComponents.GUI_DONE) { cbw ->
                bw.setSize(cbw.width, cbw.height)
                bw.setPosition(cbw.x, cbw.y)
//                bw.tooltip = cbw.tooltip
                bw.message = cbw.message
                pressAction.onPress(bw)
//                cbw.tooltip = bw.tooltip
                cbw.message = bw.message
                cbw.setSize(bw.width, bw.height)
                cbw.setPosition(bw.x, bw.y) }
                .size(50, 20)
                .build(),
                trueParent,
                LayoutWidget.Position.BELOW,
                LayoutWidget.Position.ALIGN_JUSTIFY_WEAK)
            layoutWidget.popSpacing()
            return this
        }
        /**
         * Adds a "Done" button below the previously added element, or below the defined parent
         *
         * The button automatically uses the layout BELOW, ALIGN_JUSTIFY_WEAK
         * @param pressAction [ButtonWidget.PressAction] - defines the buttons action when clicked
         * @param parent String, optional. defines the parent element for this button. by default (null), will be the previously added element.
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        @JvmOverloads
        fun addDoneWidget(pressAction: Consumer<CustomButtonWidget> = Consumer { pop() }, parent: String? = null, spacingH: Int = 4): Builder {
            val trueParent = parent ?: layoutWidget.lastElement()
            layoutWidget.pushSpacing(UnaryOperator.identity()) { _ -> spacingH }
            add(
                "done_for_$trueParent",
                CustomButtonWidget.builder(CommonComponents.GUI_DONE, pressAction).size(50, 20).build(),
                trueParent,
                LayoutWidget.Position.BELOW,
                LayoutWidget.Position.ALIGN_JUSTIFY_WEAK
            )
            layoutWidget.popSpacing()
            return this
        }
        /**
         * Defines a manual width for the widget. Will override any automatic sizing computations for width
         * @param width Int - the manual width of the Popup
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        fun width(width: Int): Builder {
            layoutWidget.setWidthQuiet(width)
            return this
        }
        /**
         * Defines a manual content width for the widget, adding padding on each side for the popup borders. Will override any automatic sizing computations for width
         * @param width Int - the manual width of the Popup
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.6.3
         */
        fun contentWidth(width: Int): Builder {
            layoutWidget.setWidthQuiet(width + layoutWidget.getGeneralHorizontalPadding() * 2)
            return this
        }
        /**
         * Defines a width function for the widget. Applies on popup init, and when the screen is resized.
         * @param widthFunction [BiFunction]&lt;Int, Int, Int&gt; - function for defining the popup widget width. Screen Width, Previous Widget Width -> New Widget Width
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.6.5
         */
        fun widthFunction(widthFunction: BiFunction<Int, Int, Int>): Builder {
            this.widthFunction = widthFunction
            return this
        }
        /**
         * Defines a manual height for the widget. Will override any automatic sizing computations for height
         * @param height Int - the manual height of the Popup
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        fun height(height: Int): Builder {
            layoutWidget.setHeightQuiet(height)
            return this
        }
        /**
         * Defines a height function for the widget. Applies on popup init, and when the screen is resized.
         * @param heightFunction [BiFunction]&lt;Int, Int, Int&gt; - function for defining the popup widget height. Screen Height, Previous Widget Height -> New Widget Height
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.6.5
         */
        fun heightFunction(heightFunction: BiFunction<Int, Int, Int>): Builder {
            this.heightFunction = heightFunction
            return this
        }
        /**
         * Defines the X positioner function for this widget, X being the left edge of the widget, border included.
         *
         * The default position function centers the widget horizontally on the screen
         * @param positionX [BiFunction]<Int, Int, Int> - The X position BiFunction: (Screen Width, Popup Width) -> X position, globally on the screen
         * @return Builder - this builder for further use
         * @see at
         * @see popupContext
         * @see screenContext
         * @see center
         * @see centerOffset
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        fun positionX(positionX: BiFunction<Int, Int, Int>): Builder {
            this.positionX = positionX
            return this
        }
        /**
         * Defines the Y positioner function for this widget, Y being the top edge of the widget, border included.
         *
         * The default position function centers the widget vertically on the screen
         * @param positionY [BiFunction]<Int, Int, Int> - The Y position BiFunction: (Screen Height, Popup Height) -> Y position, globally on the screen
         * @return Builder - this builder for further use
         * @see at
         * @see popupContext
         * @see screenContext
         * @see center
         * @see centerOffset
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        fun positionY(positionY: BiFunction<Int, Int, Int>): Builder {
            this.positionY = positionY
            return this
        }

        /**
         * Defines an action to perform when this widget is closed
         * - `onClose`
         * - Underlying element restored
         * - `afterClose`
         * @param onClose [Runnable] - the action to be performed
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        fun onClose(onClose: Runnable): Builder {
            this.onClose = onClose
            return this
        }

        /**
         * Defines an action to perform after this widget has been closed and focus returned to the underlying widget or screen
         * - `onClose`
         * - Underlying element restored
         * - `afterClose`
         * @param afterClose [Runnable] - the action to be performed
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.7.0
         */
        fun afterClose(afterClose: Runnable): Builder {
            this.afterClose = afterClose
            return this
        }

        /**
         * Defines an action to perform when this widget is clicked on. This will run *before* any click actions of child elements, and will not run at all if a suggestion window is open.
         * @param onClick [Runnable] - the action to be performed
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.6.0
         */
        fun onClick(onClick: MouseClickResult): Builder {
            this.onClick = onClick
            return this
        }

        /**
         * Defines a consumer that will run when focus is switched to an element in the popup.
         * @param consumer [Consumer]&lt;[Element]&gt; - Consumes the newly focused element.
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.6.0
         */
        fun onSwitchFocus(consumer: Consumer<GuiEventListener?>): Builder {
            this.onSwitchFocus = consumer
            return this
        }

        /**
         * The widget won't apply a layer of blur behind it when rendering.
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        fun noBlur(): Builder {
            this.blurBackground = false
            return this
        }
        /**
         * The widget won't close if a click misses its bounding box. Normal behavior closes the popup on a missed click.
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        fun noCloseOnClick(): Builder {
            this.closeOnOutOfBounds = TriState.FALSE
            return this
        }
        /**
         * The widget will close on a missed click, and it will pass the missed click to the screen underneath
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.6.6
         */
        fun closeAndPassOnClick(): Builder {
            this.closeOnOutOfBounds = TriState.TRUE
            return this
        }
        /**
         * Defines a custom background texture for the popup. Should be a Nine Slice texture
         *
         * NOTE: The border padding on a Popup is 8, inclusive of visual border and any "blank space" between the border and edges of elements.
         * @param id Identifier - the sprite identifier of the custom background
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        fun background(id: Identifier): Builder {
            this.background = id
            return this
        }
        /**
         * Appends a custom narration message to the end of the Popup title.
         *
         * This narration will be in the TITLE narration part, so it will narrate directly after the main title, and before any other narration such as USAGE, HINT, etc. There is a pause in narration between the title and each appended message
         * @param message [Text] - the massage to be appended
         * @return Builder - this builder for further use
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        fun additionalNarration(message: Component): Builder {
            additionalTitleNarration.add(message)
            return this
        }

        /**
         * Builds this builder
         * @return [PopupWidget] - the built widget
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        fun build(): PopupWidget {

            val narratedTitle = title.copy()
            for (additional in additionalTitleNarration) {
                narratedTitle.append(", ".lit()).append(additional)
            }

            if (layouts.size != 1) {
                FC.DEVLOG.warn("Un-popped child layouts detected in PopupWidget builder")
            }

            val totalLayouts = layouts + poppedLayouts

            totalLayouts.forEach{ it.compute(true) }
            val children: MutableList<GuiEventListener> = mutableListOf()
            val selectables: MutableList<NarratableEntry> = mutableListOf()
            val drawables: MutableList<Renderable> = mutableListOf()
            totalLayouts.forEach{ it.categorize(children, drawables, selectables) { el ->
                    if (el is AbstractStringWidget) {
                        val msg = el.message
                        if (msg != title) {
                            narratedTitle.append(", ".lit()).append(msg)
                        }
                    }
                }
            }

            val baseX = baseLayoutWidget.x
            val baseY = baseLayoutWidget.y

            var minX = baseX
            var minY = baseY
            var maxX = baseX + baseLayoutWidget.width
            var maxY = baseY + baseLayoutWidget.height

            for (layout in totalLayouts) {
                val testX = layout.x
                if (testX < minX) minX = testX
                val testMaxX = testX + layout.width
                if (testMaxX > maxX) maxX = testMaxX
                val testY = layout.y
                if (testY < minY) minY = testY
                val testMaxY = testY + layout.height
                if (testMaxY > maxY) maxY = testMaxY
            }

            val xOffset = baseX - minX
            val yOffset = baseY - minY
            val wOffset = baseLayoutWidget.width - (maxX - minX)
            val hOffset = baseLayoutWidget.height - (maxY - minY)

            val positioner = Positioner { x, y, w, h ->
                baseLayoutWidget.setPosition(x + xOffset, y + yOffset)
                baseLayoutWidget.setDimensions(w + wOffset, h + hOffset)
                for (layout in poppedLayouts) {
                    layout.updateElements()
                }
            }

            val drawAreas = if (totalLayouts.size == 1) listOf() else totalLayouts

            val layoutDimensions: Supplier<Pair<Int, Int>> = Supplier {
                val bX = baseLayoutWidget.x
                val bY = baseLayoutWidget.y

                var mnX = bX
                var mnY = bY
                var mxX = bX + baseLayoutWidget.width
                var mxY = bY + baseLayoutWidget.height

                for (layout in totalLayouts) {
                    val testX = layout.x
                    if (testX < mnX) mnX = testX
                    val testMaxX = testX + layout.width
                    if (testMaxX > mxX) mxX = testMaxX
                    val testY = layout.y
                    if (testY < mnY) mnY = testY
                    val testMaxY = testY + layout.height
                    if (testMaxY > mxY) mxY = testMaxY
                }
                Pair(max(layoutWidget.width, mxX - mnX), max(layoutWidget.height, mxY - mnY))
            }


            return PopupWidget(narratedTitle, max(layoutWidget.width, maxX - minX), max(layoutWidget.height, maxY - minY), Context(blurBackground, closeOnOutOfBounds, background, positionX, positionY, positioner, layoutDimensions, widthFunction, heightFunction, onClose, afterClose, onClick, onSwitchFocus, children, selectables, drawables, drawAreas))
        }

        ////////////////////////////////////////////////////////////////////////////////////////////////////////////////

        /**
         * Default position BiFunctions that can be used with [positionX] and [positionY]
         * @author fzzyhmstrs
         * @since 0.2.0
         */
        //client
        companion object Positioners {
            /**
             * Positions a Popup dimension at an absolute location
             *
             * The position will not change on resize or other events, so use wisely.
             * @param a Int - the position to apply
             * @return BiFunction<Int, Int, Int> - the positioner function to apply to positionX or positionY in the Builder
             * @author fzzyhmstrs
             * @since 0.2.0
             */
            fun abs(a: Int): BiFunction<Int, Int, Int> {
                return BiFunction { _, _ -> a }
            }

            /**
             * Positions a Popup dimension at a specific location
             *
             * The position will be bound to the screen dimensions automatically (the popup won't overflow "off-screen")
             * @param a Supplier<Int> - the position to apply
             * @return BiFunction<Int, Int, Int> - the positioner function to apply to positionX or positionY in the Builder
             * @author fzzyhmstrs
             * @since 0.2.0
             */
            fun at(a: Supplier<Int>): BiFunction<Int, Int, Int> {
                return BiFunction { sd, d -> max(min(sd - d, a.get()), 0) }
            }

            /**
             * Positions a Popup dimension based on Popup dimension context
             *
             * The position will be bound to the screen dimensions automatically (the popup won't overflow "off-screen")
             * @param f Function<Int, Int> - function to provide the dimension. Supplies the corresponding widget size in the relevant dimension (PositionX -> widget width, etc)
             * @return BiFunction<Int, Int, Int> - the positioner function to apply to positionX or positionY in the Builder
             * @author fzzyhmstrs
             * @since 0.2.0
             */
            fun popupContext(f: Function<Int, Int>): BiFunction<Int, Int, Int> {
                return BiFunction { sd, d -> max(min(sd - d, f.apply(d)), 0) }
            }
            /**
             * Positions a Popup dimension at an absolute location, bounded by the screen
             *
             * The position will not change on resize or other events, so use wisely.
             * @param a Int - the position to apply
             * @return BiFunction<Int, Int, Int> - the positioner function to apply to positionX or positionY in the Builder
             * @author fzzyhmstrs
             * @since 0.6.0
             */
            fun absScreen(a: Int): BiFunction<Int, Int, Int> {
                return BiFunction { sd, d -> max(min(sd - d, a), 0) }
            }
            /**
             * Positions a Popup dimension based on screen dimension context
             *
             * The position will be bound to the screen dimensions automatically (the popup won't overflow "off-screen")
             * @param f Function<Int, Int> - function to provide the dimension. Supplies the corresponding screen size in the relevant dimension (PositionX -> screen width, etc)
             * @return BiFunction<Int, Int, Int> - the positioner function to apply to positionX or positionY in the Builder
             * @author fzzyhmstrs
             * @since 0.2.0
             */
            fun screenContext(f: Function<Int, Int>): BiFunction<Int, Int, Int> {
                return BiFunction { sd, d -> max(min(sd - d, f.apply(sd)), 0) }
            }
            /**
             * Positions a Popup in the center of the screen
             *
             * This is the default behavior of the Builder, so typically won't be needed separately.
             * @return BiFunction<Int, Int, Int> - the positioner function to apply to positionX or positionY in the Builder
             * @author fzzyhmstrs
             * @since 0.2.0
             */

            fun center(): BiFunction<Int, Int, Int> {
                return BiFunction { sd, d -> sd/2 - d/2 }
            }
            /**
             * Positions a Popup in the center of the screen, offset by the provided amount
             *
             * The position will be bound to the screen dimensions automatically (the popup won't overflow "off-screen")
             * @param o Supplier<Int> - the position offset to apply
             * @return BiFunction<Int, Int, Int> - the positioner function to apply to positionX or positionY in the Builder
             * @author fzzyhmstrs
             * @since 0.2.0
             */
            fun centerOffset(o: Supplier<Int>): BiFunction<Int, Int, Int> {
                return BiFunction { sd, d -> max(min(sd - d, (sd/2 - d/2 + o.get())), 0) }
            }
        }
    }

    private fun interface Positioner {
        fun position(x: Int, y: Int, width: Int, height: Int)
    }

    /**
     * Applies a click action from provided inputs and returns a [ClickResult]. Used to perform an action in a Popup besides actions laid-out widgets may trigger, such as a special action if a click misses the popup.
     * @author fzzyhmstrs
     * @since 0.6.0
     */
    @FunctionalInterface
    fun interface MouseClickResult {

        /**
         * Apply a click and return a result.
         * @param mouseX Double - x position of the mouse click
         * @param mouseY Double - y position of the mouse click
         * @param isMouseOver whether the click is over this popup or missing it
         * @param button Int code of the button click
         * @return [ClickResult] for the action.
         * @author fzzyhmstrs
         * @since 0.6.0
         */
        fun onClick(mouseX: Double, mouseY: Double, isMouseOver: Boolean, button: Int): ClickResult
    }

    /**
     * A result of a click action.
     * @author fzzyhmstrs
     * @since 0.6.0
     */
    enum class ClickResult {

        /**
         * Indicates that the action is "passing" the click to the screen underneath rather than using it on the popup. This should typically not be returned if isMouseOver is true in [MouseClickResult.onClick]
         * @author fzzyhmstrs
         * @since 0.6.0
         */
        PASS,
        /**
         * Indicates that the action has been "consumed" by the click, the screen will do nothing. The default return
         * @author fzzyhmstrs
         * @since 0.6.0
         */
        USE
    }

    private class Context(
        val blurBackground: Boolean,
        val closeOnOutOfBounds: TriState,
        val background: Identifier,
        val positionX: BiFunction<Int, Int, Int>,
        val positionY: BiFunction<Int, Int, Int>,
        val positioner: Positioner,
        val layoutDimensions: Supplier<Pair<Int, Int>>,
        val widthFunction: BiFunction<Int, Int, Int>,
        val heightFunction: BiFunction<Int, Int, Int>,
        val onClose: Runnable,
        val afterClose: Runnable,
        val onClick: MouseClickResult,
        val onSwitchFocus: Consumer<GuiEventListener?>,
        val children: List<GuiEventListener>,
        val selectables: List<NarratableEntry>,
        val drawables: List<Renderable>,
        val drawAreas: List<LayoutElement>
    )

    /**
     * Defines what side of the parent popup the child will appear from
     * @author fzzyhmstrs
     * @since 0.7.2
     */
    @Suppress("DEPRECATION")
    enum class ChildPosition(internal val position: LayoutWidget.PositionRelativePos) {
        /**
         * Child layout will appear below the main popup, spaced by the base `spacingH` of the parent popup away from the parent
         * @author fzzyhmstrs
         * @since 0.7.2
         */
        BELOW(LayoutWidget.PositionRelativePos.BELOW),
        /**
         * Child layout will appear to the right of the main popup, spaced by the base `spacingW` of the parent popup away from the parent
         * @author fzzyhmstrs
         * @since 0.7.2
         */
        RIGHT(LayoutWidget.PositionRelativePos.RIGHT)
    }
}