package pt.graveto.calc

import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/**
 * ProfilesUi - the row above the category bar ("Dia a Dia v ... Today: 18.54 EUR") and the
 * picking/management of category PROFILES (ProfilesModel.kt).
 *
 *  - Tapping the profile name opens the picker (switch profile in one tap + "Manage profiles").
 *  - Manage profiles: tapping a profile -> Activate / Rename / Duplicate / Delete (the seed
 *    profiles "Dia a Dia", "Fim de Semana" and "Viagem" cannot be deleted).
 *  - Travel mode: turning the plane on switches by itself to the "Viagem" profile; turning off goes back
 *    (TravelMode.setTravelMode).
 */

/** The 22dp row: active profile on the left, TODAY total (EUR) on the right. */
internal fun MainActivity.buildInfoRow(): View {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(0xFF1E1E1E.toInt()); setPadding(dp(12), 0, dp(12), 0)
    }
    val pl = TextView(this).apply {
        textSize = 12f; setTextColor(UI_ACCENT); setTypeface(typeface, Typeface.BOLD)
        setSingleLine(); gravity = Gravity.CENTER_VERTICAL
        contentDescription = t(R.string.profile_label)
        addTapRipple()
        setOnClickListener { openProfilePicker() }
    }
    val tl = TextView(this).apply {
        textSize = 12f; setTextColor(0xCCFFFFFF.toInt()); setSingleLine(); gravity = Gravity.CENTER_VERTICAL or Gravity.END
    }
    row.addView(pl, LinearLayout.LayoutParams(0, MP, 1f))
    row.addView(tl, LinearLayout.LayoutParams(WC, MP))
    profileLabel = pl
    todayLabel = tl
    refreshInfoRow()
    return row
}

/** Updates "profile v" and "Today: x EUR" (call after saving/deleting/undoing/returning to the app). */
internal fun MainActivity.refreshInfoRow() {
    val pl = profileLabel ?: return
    val tl = todayLabel ?: return
    val db = Expenses.get(this).readableDatabase
    pl.text = profileName(db, activeProfileId(this)) + " ▾"
    val b = histBounds(HistPeriod.TODAY)
    val tot = totalEurInRange(this, b.first, b.second)
    tl.text = t(R.string.today_line, fmt(tot.first))
}

/** Switches the active profile: reloads the categories and rebuilds the bar. Missing profile -> "Dia a Dia". */
internal fun MainActivity.switchProfile(id: Long) {
    val db = Expenses.get(this).readableDatabase
    val target = if (profileExists(db, id)) id else PROFILE_DEFAULT_ID
    if (barOrganize) exitOrganize()
    if (target != activeProfileId(this)) {
        setActiveProfileId(this, target)
        loadCategories()
        refreshActionBar()
    }
    refreshInfoRow()
}

/** Quick profile picker. */
internal fun MainActivity.openProfilePicker() {
    val db = Expenses.get(this).readableDatabase
    val profiles = queryProfiles(db)
    val active = activeProfileId(this)
    dialogSheet(t(R.string.profiles_title)) { wrap ->
        profiles.forEachIndexed { i, p ->
            if (i > 0) wrap.addView(uiDivider(), LinearLayout.LayoutParams(MP, 1))
            wrap.addView(uiRow(p.nome, if (p.id == active) "✓" else null) {
                closeSheet(); switchProfile(p.id)
            }, LinearLayout.LayoutParams(MP, WC))
        }
        wrap.addView(uiBtn(t(R.string.profiles_manage), UI_NEUTRAL).apply {
            setOnClickListener { closeSheet(); openProfilesManager() }
        }, LinearLayout.LayoutParams(MP, dp(46)).apply { setMargins(0, dp(14), 0, 0) })
    }
}

/** Management: profile list (tap opens the actions) + "New profile". */
internal fun MainActivity.openProfilesManager() {
    val db = Expenses.get(this).readableDatabase
    val profiles = queryProfiles(db)
    val active = activeProfileId(this)
    dialogSheet(t(R.string.profiles_manage)) { wrap ->
        profiles.forEachIndexed { i, p ->
            if (i > 0) wrap.addView(uiDivider(), LinearLayout.LayoutParams(MP, 1))
            val tag = if (p.id == active) "✓" else null
            wrap.addView(uiRow(p.nome, tag) { closeSheet(); profileActions(p) }, LinearLayout.LayoutParams(MP, WC))
        }
        wrap.addView(uiBtn(t(R.string.profile_new), UI_OK).apply {
            setOnClickListener {
                closeSheet()
                // "New profile" = copy of the active profile (categories and subcategories), so it does not start empty
                askProfileName(t(R.string.profile_new), "", null) { nome ->
                    duplicateProfile(Expenses.get(this@openProfilesManager).writableDatabase, active, nome)
                    toast(t(R.string.profile_created))
                    openProfilesManager()
                }
            }
        }, LinearLayout.LayoutParams(MP, dp(46)).apply { setMargins(0, dp(14), 0, 0) })
    }
}

/** Actions on a profile (standard centered dialog). */
private fun MainActivity.profileActions(p: CategoryProfile) {
    uiDialog { wrap, dismiss ->
        wrap.addView(TextView(this).apply {
            text = p.nome; textSize = 18f; setTextColor(UI_TEXT)
            setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
        }, LinearLayout.LayoutParams(MP, WC))
        if (p.id <= PROFILE_BUILTIN_MAX_ID) wrap.addView(TextView(this).apply {
            text = t(R.string.profile_builtin_note); textSize = 12f; setTextColor(UI_TEXT_FAINT)
            gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(6))
        }, LinearLayout.LayoutParams(MP, WC))
        fun action(label: String, color: Int, act: () -> Unit) {
            wrap.addView(uiBtn(label, color).apply { setOnClickListener { dismiss(); act() } },
                LinearLayout.LayoutParams(MP, dp(44)).apply { setMargins(0, dp(4), 0, dp(4)) })
        }
        action(t(R.string.profile_activate), UI_OK) { switchProfile(p.id) }
        action(t(R.string.profile_edit), UI_NEUTRAL) {
            askProfileName(t(R.string.profile_edit), p.nome, p.nome) { nome ->
                renameProfile(Expenses.get(this).writableDatabase, p.id, nome)
                refreshInfoRow()
                toast(t(R.string.profile_renamed))
                openProfilesManager()
            }
        }
        action(t(R.string.profile_duplicate), UI_NEUTRAL) {
            askProfileName(t(R.string.profile_duplicate), t(R.string.profile_copy_suffix, p.nome), null) { nome ->
                duplicateProfile(Expenses.get(this).writableDatabase, p.id, nome)
                toast(t(R.string.profile_created))
                openProfilesManager()
            }
        }
        if (p.id > PROFILE_BUILTIN_MAX_ID) action(t(R.string.profile_delete), UI_DANGER) {
            uiConfirm(t(R.string.profile_delete), t(R.string.profile_delete_confirm, p.nome),
                t(R.string.ui_010), true) {
                deleteProfile(Expenses.get(this).writableDatabase, p.id)
                if (activeProfileId(this) == p.id) switchProfile(PROFILE_DEFAULT_ID) else refreshInfoRow()
                toast(t(R.string.profile_deleted))
                openProfilesManager()
            }
        }
        wrap.addView(View(this), LinearLayout.LayoutParams(MP, dp(4)))
    }
}

/**
 * Asks for a profile name. [ownName] = the name the profile ALREADY has (when editing, keeping the same
 * name is valid); otherwise null: any existing name (case-insensitive) is rejected.
 */
private fun MainActivity.askProfileName(title: String, initial: String, ownName: String?, onOk: (String) -> Unit) {
    var field: EditText? = null
    val dlg = uiDialog { wrap, dismiss ->
        wrap.addView(TextView(this).apply {
            text = title; textSize = 18f; setTextColor(UI_TEXT)
            setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(12))
        }, LinearLayout.LayoutParams(MP, WC))
        val et = uiInput(t(R.string.profile_name_hint)).apply {
            setText(initial); setSelectAllOnFocus(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        }
        field = et
        wrap.addView(et, LinearLayout.LayoutParams(MP, dp(48)))
        val cancel = uiBtn(t(R.string.ui_006), UI_NEUTRAL).apply { setOnClickListener { dismiss() } }
        val ok = uiBtn(t(R.string.ui_007), UI_OK).apply {
            setOnClickListener {
                val nome = et.text.toString().trim()
                val db = Expenses.get(this@askProfileName).readableDatabase
                val taken = queryProfiles(db).any { it.nome.equals(nome, true) && !it.nome.equals(ownName ?: "", true) }
                when {
                    nome.isBlank() -> toast(t(R.string.ui_012))
                    taken -> toast(t(R.string.profile_name_taken))
                    else -> { dismiss(); onOk(nome) }
                }
            }
        }
        wrap.addView(uiBtnRow(cancel, ok), LinearLayout.LayoutParams(MP, WC))
    }
    // The activity uses stateAlwaysHidden: ask for the keyboard explicitly for the text field.
    dlg.window?.setSoftInputMode(
        WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    field?.postDelayed({
        field?.requestFocus()
        val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.showSoftInput(field, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
    }, 150)
}
