package pt.graveto.calc

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * ActionBarComponent - the CATEGORY bar (icons drawn in code, CatGlyphs).
 *
 * LAYOUT (08-11): the MAIN categories of the active profile go in a HorizontalScrollView (normal,
 * finite horizontal scroll); the divider and the 3 actions (Pencil / grid / +) stay FIXED
 * on the right. A category with SUBCATEGORIES shows a small dot and, on tap, opens a quick popup
 * to choose the subcategory (or the main one itself).
 *
 * ORGANIZE MODE (replaces "drag + edit on release", which was confusing):
 *  - Outside the mode: tapping a category SAVES the expense (as always).
 *  - LONG PRESS on a category enters the mode (white rings + "Organize ... [Done]" strip); the
 *    same touch can continue straight into a drag. Releasing after a drag ONLY moves: never edits.
 *  - In the mode: DRAGGING moves (neighbours make room; the order is saved to the database on release),
 *    dragging ABOVE the bar (trash zone) and releasing REMOVES (with confirmation),
 *    TAPPING opens the editor. Tapping does not save expenses. "Done" (or "back") exits.
 *  - On the 3 actions, long press opens the full editor (vc73).
 */

internal fun MainActivity.buildActionBar(): View {
    val bar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setBackgroundColor(0xFF1E1E1E.toInt())
        setPadding(0, 0, 0, 0)
        clipChildren = false; clipToPadding = false   // the icon shadow is not clipped
    }
    actionBar = bar
    fillActionBar(bar)
    return bar
}

internal fun MainActivity.refreshActionBar() {
    barDragging = false   // safety net: never leave drag mode "stuck" if the bar is rebuilt
    dismissSubPopup()
    actionBar?.let { it.removeAllViews(); fillActionBar(it) }
}

private fun MainActivity.fillActionBar(bar: LinearLayout) {
    val tops = topLevelCats(categories)               // top-level only; the subs live in the popup
    val catRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        clipChildren = false; clipToPadding = false
    }
    val scroll = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        addView(catRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
    bar.addView(scroll, LinearLayout.LayoutParams(0, MP, 1f))
    bar.addView(View(this).apply { setBackgroundColor(0x33FFFFFF) },
        LinearLayout.LayoutParams(dp(1), dp(27)).apply { gravity = Gravity.CENTER_VERTICAL })
    for (k in 0..2) bar.addView(toolSlot(k), LinearLayout.LayoutParams(dp(42), MP))

    val catSlots = ArrayList<FrameLayout>()
    tops.forEachIndexed { i, cat ->
        val slot = categorySlot(i, cat, catSlots, scroll)
        catSlots.add(slot)
        catRow.addView(slot, LinearLayout.LayoutParams(dp(46), MP))
    }
}

private fun View.bounce() {
    animate().scaleX(0.8f).scaleY(0.8f).setDuration(100).withEndAction {
        animate().scaleX(1f).scaleY(1f).setDuration(100).start()
    }.start()
}

private fun MainActivity.tapFeedback(v: View) {
    if (haptic) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    v.bounce()
}

/** The 3 FLAT actions (no ball): 0 = Pencil (note), 1 = grid (all categories), 2 = + (new). */
private fun MainActivity.toolSlot(kind: Int): View {
    val circle = CatGlyphView(this).apply {
        background = null
        glyphColor = 0xFFE8E8EC.toInt(); glyphScale = 0.72f
        when (kind) {
            0 -> {
                icon = R.drawable.ic_cat_pencil
                contentDescription = t(R.string.ui_000)
                setOnClickListener { tapFeedback(it); showNoteDialog() }          // "Add note" modal
            }
            1 -> {
                icon = R.drawable.ic_cat_zgrid
                contentDescription = t(R.string.ui_001)
                setOnClickListener { tapFeedback(it); openAllCategoriesSheet() }  // ALL categories
            }
            else -> {
                icon = R.drawable.ic_cat_plus
                contentDescription = t(R.string.ui_002)
                setOnClickListener { tapFeedback(it); openNewCategorySheet() }    // new category
            }
        }
        setOnLongClickListener {
            if (haptic) it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            openCategoryEditor()                                                   // full editor
            true
        }
    }
    val slot = FrameLayout(this)
    slot.addView(circle, FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER))
    slot.setOnClickListener { circle.performClick() }                              // target = whole slot
    slot.setOnLongClickListener { circle.performLongClick() }
    return slot
}

/** A MAIN category of the bar (tap = save/open subcategories; long press = organize). */
private fun MainActivity.categorySlot(
    i: Int, cat: CatDef, catSlots: ArrayList<FrameLayout>, scroll: HorizontalScrollView
): FrameLayout {
    val slot = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
    var dragging = false        // dragging THIS category right now
    var startRawX = 0f
    var startScrollX = 0
    var dragTo = i
    var overTrash = false
    val hasSubs = childrenOf(categories, cat.nome).isNotEmpty()
    fun beginDrag() {           // "lifts" the icon; global gestures off (barDragging)
        dragging = true; dragTo = i; overTrash = false; barDragging = true
        startScrollX = scroll.scrollX
        slot.parent?.requestDisallowInterceptTouchEvent(true)
        scroll.requestDisallowInterceptTouchEvent(true)
        slot.translationZ = dp(6).toFloat()
        slot.animate().scaleX(1.18f).scaleY(1.18f).setDuration(120).start()
        organizeBanner?.visibility = View.INVISIBLE
        showTrashZone()
    }
    val circle = CatGlyphView(this).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL; setColor(cat.cor)
            if (barOrganize) setStroke(dp(2), 0xFFFFFFFF.toInt())     // ring = organize mode
        }
        icon = cat.icon                       // glyph drawn in code (CatGlyphs)
        glyphColor = 0xFF1B1E24.toInt(); glyphScale = 0.64f; strokeUnits = 2.1f
        badge = hasSubs                       // small dot: "has subcategories"
        contentDescription = cat.nome
        elevation = dp(2).toFloat()           // soft shadow = depth (Paulo 16:18:10)
        addTapRipple()
        setOnClickListener {
            if (barOrganize) { editCategoryByName(cat.nome); return@setOnClickListener }   // safety net
            tapFeedback(it)
            if (hasSubs) { showSubPopup(it, cat); return@setOnClickListener }              // escolher a subcategoria
            // Saves (with the pending note, if any) and shows the "Saved" pill.
            // 1 s white border glow ONLY when the save is accepted.
            if (saveExpense(cat.nome)) {
                (it.background as? GradientDrawable)?.let { bg ->
                    bg.setStroke(dp(2), 0xFFFFFFFF.toInt())
                    it.postDelayed({ bg.setStroke(0, 0xFFFFFFFF.toInt()) }, 1000)
                }
                showCategoryTooltip(it, cat.nome)   // balloon with the name (Paulo 17:16:02)
            }
        }
        setOnLongClickListener {
            if (haptic) it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            // Enters ORGANIZE mode and the same touch can continue into a drag.
            // Releasing NEVER opens the editor (edit = tap, already inside the mode).
            enterOrganize()
            beginDrag()
            true
        }
    }
    slot.addView(circle, FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER))

    // The tap target is the BALL (child of the slot): the listener must go on both views.
    val dragTouch = View.OnTouchListener { _, ev ->
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startRawX = ev.rawX
                if (barOrganize) {
                    barDragging = true                       // the touch is OURS (no global gestures)
                    slot.parent?.requestDisallowInterceptTouchEvent(true)
                    scroll.requestDisallowInterceptTouchEvent(true)   // dragging beats bar scrolling
                }
                barOrganize                                  // outside the mode: not consumed (tap/long press/scroll normal)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!barOrganize && !dragging) false
                else {
                    // organize mode: the drag starts after moving past the "slop" (no long press)
                    if (!dragging && Math.abs(ev.rawX - startRawX) > ViewConfiguration.get(this).scaledTouchSlop) beginDrag()
                    if (dragging) {
                        // near the bar edges, scrolls it to reach the hidden categories
                        val sl = IntArray(2); scroll.getLocationOnScreen(sl)
                        if (ev.rawX < sl[0] + dp(40)) scroll.scrollBy(-dp(10), 0)
                        else if (ev.rawX > sl[0] + scroll.width - dp(40)) scroll.scrollBy(dp(10), 0)
                        val dx = ev.rawX - startRawX + (scroll.scrollX - startScrollX)
                        slot.translationX = dx
                        val w = slot.width.toFloat().coerceAtLeast(1f)
                        dragTo = (i + Math.round(dx / w)).coerceIn(0, catSlots.size - 1)
                        catSlots.forEachIndexed { j, other ->
                            if (other !== slot) other.translationX = when {
                                dragTo > i && j in (i + 1)..dragTo -> -w          // the neighbours make room
                                dragTo < i && j in dragTo until i -> w
                                else -> 0f
                            }
                        }
                        // ABOVE the bar = trash zone (releasing here removes the category)
                        val barLoc = IntArray(2); actionBar?.getLocationOnScreen(barLoc)
                        val over = ev.rawY < barLoc[1] - dp(30)
                        if (over != overTrash) { overTrash = over; setTrashActive(over) }
                    }
                    true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val up = ev.actionMasked == MotionEvent.ACTION_UP
                when {
                    dragging -> {
                        // Releasing after a drag: ONLY moves/saves the order (or removes, in the trash).
                        // Never opens the editor.
                        dragging = false; barDragging = false
                        slot.parent?.requestDisallowInterceptTouchEvent(false)
                        val to = dragTo
                        val remove = up && overTrash
                        hideTrashZone()
                        organizeBanner?.visibility = View.VISIBLE
                        if (!remove && up && to != i) {
                            categories = moveTopLevel(categories, i, to)    // mains + their subs
                            saveCategories()                                // new order to the DATABASE on release
                        }
                        slot.post { refreshActionBar() }                    // rebuilds the bar: positions and scales restored
                        if (remove) askRemoveCategory(cat.nome)
                        true
                    }
                    barOrganize -> {
                        // Organize mode + tap (no drag) = EDIT this category
                        barDragging = false
                        if (up) editCategoryByName(cat.nome)
                        true
                    }
                    else -> false
                }
            }
            else -> barOrganize || dragging
        }
    }
    circle.setOnTouchListener(dragTouch)
    slot.setOnTouchListener(dragTouch)

    // vc74: tap target = WHOLE SLOT (any pixel of the square) - delegates to the ball listeners.
    slot.setOnClickListener { circle.performClick() }
    slot.setOnLongClickListener { circle.performLongClick() }
    return slot
}

/** Opens the category editor (index in the full list, which includes subcategories). */
private fun MainActivity.editCategoryByName(nome: String) {
    val idx = categories.indexOfFirst { it.nome == nome }
    if (idx >= 0) showEditCategoryDialog(idx)
}

/** Removes a category (and its subcategories) from the active profile - after confirming.
 * Already saved records stay intact (they store the category name). */
internal fun MainActivity.askRemoveCategory(nome: String) {
    val subs = childrenOf(categories, nome).size
    val msg = if (subs > 0) t(R.string.cat_remove_msg_subs, nome, subs) else t(R.string.cat_remove_msg, nome)
    uiConfirm(t(R.string.cat_remove_title), msg, t(R.string.ui_010), true) {
        categories = categories.filter { it.nome != nome && it.parent != nome }.toMutableList()
        saveCategories()
        refreshActionBar()
        editorGridBox?.let { fillEditorGrid(it) }   // editor open: the grid refreshes
        toast(t(R.string.cat_removed))
    }
}

// ------------------------------------------------------------ organize mode

/** Anel branco em todas as categorias (percorre a barra, incluindo o scroll). */
private fun MainActivity.ringCategories(v: View) {
    if (v is CatGlyphView) {
        (v.background as? GradientDrawable)?.setStroke(dp(2), 0xFFFFFFFF.toInt())   // the 3 actions have no ball
        return
    }
    if (v is ViewGroup) for (k in 0 until v.childCount) ringCategories(v.getChildAt(k))
}

/** Entra no MODO ORGANIZAR sem refazer a barra (o toque em curso continua a funcionar). */
internal fun MainActivity.enterOrganize() {
    if (barOrganize) return
    barOrganize = true
    actionBar?.let { ringCategories(it) }
    showOrganizeBanner()
}

/** Leaves organize mode ("Done" or "back"): removes the strip and rebuilds the bar without rings. */
internal fun MainActivity.exitOrganize() {
    barOrganize = false
    barDragging = false
    organizeBanner?.let { contentBox.removeView(it) }
    organizeBanner = null
    hideTrashZone()
    refreshActionBar()
}

/** Centra [v] por cima da barra de categorias (depois de medida). */
private fun MainActivity.placeAboveBar(v: View) {
    v.post {
        val bar = actionBar ?: return@post
        val al = IntArray(2); bar.getLocationOnScreen(al)
        val cl = IntArray(2); contentBox.getLocationOnScreen(cl)
        v.translationX = ((contentBox.width - v.width) / 2).toFloat().coerceAtLeast(0f)
        v.translationY = (al[1] - cl[1] - v.height - dp(10)).toFloat().coerceAtLeast(0f)
    }
}

/** Faixa por cima da barra: «Organizar: arrasta para mover · toca para editar» + [Concluir]. */
private fun MainActivity.showOrganizeBanner() {
    organizeBanner?.let { contentBox.removeView(it) }
    val banner = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = uiRounded(0xF2323238.toInt(), 18)
        setPadding(dp(14), dp(6), dp(6), dp(6))
        elevation = dp(8).toFloat()
    }
    banner.addView(TextView(this).apply {
        text = t(R.string.organize_hint); textSize = 13f; setTextColor(0xFFFFFFFF.toInt())
    })
    banner.addView(TextView(this).apply {
        text = t(R.string.organize_done); textSize = 13f; setTextColor(0xFFFFFFFF.toInt())
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        background = uiRounded(UI_OK, 14)
        setPadding(dp(12), dp(6), dp(12), dp(6))
        setOnClickListener { exitOrganize() }
    }, LinearLayout.LayoutParams(WC, WC).apply { marginStart = dp(10) })
    contentBox.addView(banner, FrameLayout.LayoutParams(WC, WC))
    organizeBanner = banner
    placeAboveBar(banner)
}

/** Zona do CAIXOTE: aparece por cima da barra enquanto se arrasta uma categoria. */
private fun MainActivity.showTrashZone() {
    if (trashZone != null) return
    val zone = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        background = uiRounded(0xCCB3261E.toInt(), 22)
        setPadding(dp(16), 0, dp(18), 0)
        elevation = dp(8).toFloat(); alpha = 0.8f
    }
    zone.addView(CatGlyphView(this).apply {
        icon = CatGlyphs.TRASH; glyphColor = 0xFFFFFFFF.toInt(); glyphScale = 0.8f
    }, LinearLayout.LayoutParams(dp(28), dp(28)))
    zone.addView(TextView(this).apply {
        text = t(R.string.cat_trash_hint); textSize = 13f; setTextColor(0xFFFFFFFF.toInt())
        setPadding(dp(8), 0, 0, 0)
    })
    contentBox.addView(zone, FrameLayout.LayoutParams(WC, dp(44)))
    trashZone = zone
    placeAboveBar(zone)
}

private fun MainActivity.setTrashActive(on: Boolean) {
    trashZone?.animate()?.alpha(if (on) 1f else 0.8f)?.scaleX(if (on) 1.08f else 1f)?.scaleY(if (on) 1.08f else 1f)?.setDuration(100)?.start()
}

private fun MainActivity.hideTrashZone() {
    trashZone?.let { contentBox.removeView(it) }
    trashZone = null
}

// ------------------------------------------------------------ subcategorias

internal fun MainActivity.dismissSubPopup() {
    subPopup?.let { contentBox.removeView(it) }
    subPopup = null
}

/** Quick popup above the bar: the top-level itself + its subcategories. Choosing saves. */
private fun MainActivity.showSubPopup(anchor: View, parent: CatDef) {
    dismissSubPopup()
    val items = listOf(parent) + childrenOf(categories, parent.nome)
    val scrim = FrameLayout(this).apply { setOnClickListener { dismissSubPopup() } }   // tap outside closes
    val panel = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = uiRounded(0xF2232328.toInt(), 16)
        setPadding(dp(6), dp(6), dp(6), dp(6))
        elevation = dp(10).toFloat()
    }
    items.forEachIndexed { k, c ->
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(6), dp(18), dp(6))
            addTapRipple()
            setOnClickListener {
                dismissSubPopup()
                if (haptic) it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                if (saveExpense(c.nome)) showCategoryTooltip(anchor, c.nome)
            }
        }
        row.addView(CatGlyphView(this).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c.cor) }
            icon = c.icon
            glyphColor = 0xFF1B1E24.toInt(); glyphScale = 0.6f
        }, LinearLayout.LayoutParams(dp(34), dp(34)))
        row.addView(TextView(this).apply {
            text = if (k == 0) c.nome else "↳ " + c.nome
            textSize = 15f; setTextColor(0xFFFFFFFF.toInt()); setPadding(dp(12), 0, 0, 0)
        })
        panel.addView(row, LinearLayout.LayoutParams(WC, WC))
    }
    scrim.addView(panel, FrameLayout.LayoutParams(WC, WC))
    contentBox.addView(scrim, FrameLayout.LayoutParams(MP, MP))
    subPopup = scrim
    panel.post {
        val bar = actionBar ?: return@post
        val al = IntArray(2); bar.getLocationOnScreen(al)
        val an = IntArray(2); anchor.getLocationOnScreen(an)
        val cl = IntArray(2); contentBox.getLocationOnScreen(cl)
        val maxX = (contentBox.width - panel.width - dp(6)).coerceAtLeast(dp(6))
        panel.translationX = (an[0] - cl[0] + anchor.width / 2 - panel.width / 2).coerceIn(dp(6), maxX).toFloat()
        panel.translationY = (al[1] - cl[1] - panel.height - dp(6)).toFloat().coerceAtLeast(0f)
    }
}

/**
 * Long-press balloon (Paulo 16:18:10): dark pill anchored slightly
 * ABOVE the pressed icon - never at the bottom of the screen nor over the keyboard.
 * Position computed in code from the icon's real coordinates
 * (Toast.setGravity seria ignorado no target atual). Auto-esconde em 1,5 s.
 */
internal fun MainActivity.showAnchorTip(anchor: View, text: String) {
    tipView?.let { contentBox.removeView(it) }; tipView = null
    tipHandler.removeCallbacksAndMessages(null)
    val tip = TextView(this).apply {
        this.text = text; textSize = 13f; setTextColor(0xFFFFFFFF.toInt())
        setPadding(dp(12), dp(6), dp(12), dp(6))
        background = GradientDrawable().apply { setColor(0xE6323232.toInt()); cornerRadius = dp(12).toFloat() }
        elevation = dp(6).toFloat()
    }
    contentBox.addView(tip, FrameLayout.LayoutParams(WC, WC))
    tipView = tip
    tip.post {
        val al = IntArray(2); anchor.getLocationOnScreen(al)
        val cl = IntArray(2); contentBox.getLocationOnScreen(cl)
        val x = (al[0] + anchor.width / 2 - cl[0] - tip.width / 2).coerceIn(dp(6), contentBox.width - tip.width - dp(6))
        val y = (al[1] - cl[1] - tip.height - dp(6)).coerceAtLeast(dp(4))
        tip.translationX = x.toFloat(); tip.translationY = y.toFloat()
        tip.alpha = 0f; tip.animate().alpha(1f).setDuration(120).start()
    }
    tipHandler.postDelayed({ if (tipView === tip) { contentBox.removeView(tip); tipView = null } }, 1500)
}

/** Category-name tooltip (Paulo 17:16:02): dark balloon with white text
 * and an arrow pointing at the icon, ANCHORED ABOVE it, in the space between the list
 * and the bar - it covers neither the keyboard (below) nor the "Saved" pill (top).
 * It only appears on an ACCEPTED save (inside the if saveExpense) - it never confirms
 * failure nor fires a double insert; Pencil and "+" have no balloon.
 * Auto-dismisses in 1.8 s (requested window 1.5-2 s). No new resources (the arrow is
 * a square rotated 45 degrees) to keep the database icon IDs stable. */
internal fun MainActivity.showCategoryTooltip(anchor: View, nome: String) {
    catTooltip?.let { contentBox.removeView(it) }; catTooltip = null
    val cor = 0xE6121216.toInt()
    val bubble = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        elevation = dp(6).toFloat()
        addView(TextView(this@showCategoryTooltip).apply {
            // COMPACT (Paulo 17:50:07): smaller font + minimal padding so it does not
            // cover the last currency's value; the arrow stays attached to the icon.
            // Long names: max width + ellipsize (accessibility).
            text = nome; textSize = 12f; setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = GradientDrawable().apply { setColor(cor); cornerRadius = dp(8).toFloat() }
            setPadding(dp(10), dp(2), dp(10), dp(2))
            setSingleLine(); ellipsize = android.text.TextUtils.TruncateAt.END
            maxWidth = contentBox.width - dp(16)
        }, LinearLayout.LayoutParams(WC, WC))
        addView(View(this@showCategoryTooltip).apply {
            background = GradientDrawable().apply { setColor(cor) }
            rotation = 45f                      // rotated square = arrow pointing at the icon
        }, LinearLayout.LayoutParams(dp(7), dp(7)).apply { topMargin = -dp(3) })
    }
    contentBox.addView(bubble, FrameLayout.LayoutParams(WC, WC))
    catTooltip = bubble
    bubble.post { positionCatTooltip(anchor) }
    // Fades from 1.8 s and REMOVES at 2.0 s - the requested window (1.5-2 s).
    // Handler on the main looper (like the "Saved" pill): View.postDelayed on a
    // not-yet-attached view can get stuck; here removal is guaranteed and does
    // not depend on the animation callback.
    snackHandler.postDelayed({ if (catTooltip === bubble) bubble.animate().alpha(0f).setDuration(200).start() }, 1800)
    snackHandler.postDelayed({
        if (catTooltip === bubble) { contentBox.removeView(bubble); catTooltip = null }
    }, 2000)
}

/** Positions the COMPACT balloon (Paulo 17:50:07) by summing up the tree to the
 * contentBox (equivalent to relative getLocationOnScreen on the device; does not
 * depend on a window and is testable). NEVER covers the last currency's numeral:
 * if the balloon horizontally overlaps the last row's value, it moves down the minimum
 * needed to free the glyphs (text bottom = view bottom minus
 * font descent); the arrow stays attached to the icon (it may overlap its
 * top by up to 6dp). Without horizontal overlap it stays 3dp above the icon. */
internal fun MainActivity.positionCatTooltip(anchor: View) {
    val bubble = catTooltip ?: return
    fun treeX(v: View): Float {
        var t = 0f; var c: View? = v
        while (c != null && c != contentBox) { val u: View = c!!; t += u.left + u.translationX; c = u.parent as? View }
        return t
    }
    fun treeY(v: View): Float {
        var t = 0f; var c: View? = v
        while (c != null && c != contentBox) { val u: View = c!!; t += u.top + u.translationY; c = u.parent as? View }
        return t
    }
    val cx = treeX(anchor) + anchor.width / 2f
    val top = treeY(anchor)
    bubble.translationX = (cx - bubble.width / 2f)
        .coerceIn(dp(4).toFloat(), (contentBox.width - bubble.width - dp(4)).coerceAtLeast(dp(4)).toFloat())
    var ty = top - bubble.height - dp(3).toFloat()
    val ultima = amountViews.lastOrNull()
    if (ultima != null) {
        // The value view is WRAP_CONTENT with no padding -> the view width IS the
        // glyph span (column without gravity -> left-aligned). It only moves down
        // when the balloon actually covers the text.
        val gL = treeX(ultima) + ultima.totalPaddingLeft
        val gR = treeX(ultima) + ultima.width - ultima.totalPaddingRight
        val bL = bubble.translationX; val bR = bL + bubble.width
        if (bR > gL && bL < gR) {   // horizontal overlap with the numeral
            val txtBottom = treeY(ultima) + ultima.height - ultima.paint.descent()
            ty = ty.coerceAtLeast(txtBottom + dp(2))
                .coerceAtMost(top - bubble.height + dp(6))   // arrow always attached
        }
    }
    bubble.translationY = ty.coerceAtLeast(dp(4).toFloat())
    // FIX (21:14 bug, visual round): on the edge categories the balloon is
    // clamped to the margin and the arrow (a centered child) ended up pointing at the
    // wrong icon (measured offset: 99px). The arrow compensates for the clamp and stays
    // ALWAYS centered on the anchor icon (Paulo 17:50:07 contract), without leaving
    // the balloon body.
    val seta = (bubble as? ViewGroup)?.getChildAt(1)
    if (seta != null && bubble.width > 0 && seta.width > 0) {
        val desvio = cx - (bubble.translationX + bubble.width / 2f)
        val lim = (bubble.width - seta.width) / 2f - dp(4)
        seta.translationX = if (lim > 0) desvio.coerceIn(-lim, lim) else 0f
    }
    bubble.alpha = 0f
    bubble.animate().alpha(1f).setDuration(150).start()
}
