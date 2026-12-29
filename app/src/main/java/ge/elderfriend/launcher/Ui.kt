package ge.elderfriend.launcher

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Shared UI primitives. Everything here is deliberately big and high contrast,
 * with no gestures beyond a plain tap (the one exception is the caregiver
 * long-press, which is documented). Home tiles show the app's own logo so the
 * button is recognisable at a glance.
 */
object Ui {

    // The palette of the Elderfriend banner: ink on warm paper, with a few strong colours for meaning.
    val PAPER = Color.parseColor("#FFF3DFC4")
    val CARD = Color.parseColor("#FFFFF8EC")
    val INK = Color.parseColor("#FF3A2418")
    val SOFT = Color.parseColor("#FF5E4334")
    val LINE = Color.parseColor("#FFE5CDAE")
    val GREEN = Color.parseColor("#FF2F6B3F")
    val RED = Color.parseColor("#FFB3261E")
    val TERRACOTTA = Color.parseColor("#FFC2452D")
    val BLUE = Color.parseColor("#FF1F4E79")
    val PURPLE = Color.parseColor("#FF5A3796")
    val BROWN = Color.parseColor("#FF8A4B00")
    val YELLOW = Color.parseColor("#FFF2B632")

    /** Caregiver's text size choice: 1.0 normal, 1.15 large, 1.3 extra large. */
    fun chosenScale(ctx: Context): Float =
        ctx.getSharedPreferences("elder", Context.MODE_PRIVATE).getFloat("text_scale", 1f)

    /**
     * The factor actually applied on top of sp. sp already includes the phone's own font size, so on a phone
     * set to large text, "extra large" here stacked to ~1.7x and broke layouts (words split, lists squeezed
     * out). Cap the combined size at 1.4x the normal size.
     */
    fun scale(ctx: Context): Float {
        val phone = ctx.resources.configuration.fontScale
        return minOf(chosenScale(ctx), maxOf(1f, MAX_TEXT / phone))
    }

    private const val MAX_TEXT = 1.4f

    private const val TILE_LABEL = "tile_label"

    /**
     * Give every home tile name one size: the largest at which each name fits its own button, measured
     * directly (reading auto-sized text sizes raced the layout pass on slower phones). Runs once the
     * buttons have their final size.
     */
    fun sameLabelSize(root: android.view.ViewGroup) {
        val labels = mutableListOf<TextView>()
        fun walk(v: View) {
            if (v is TextView && v.tag == TILE_LABEL) labels += v
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        if (labels.isEmpty()) return
        if (labels.any { it.width == 0 }) {  // not laid out yet: try again after the next layout pass
            root.viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
                override fun onGlobalLayout() {
                    root.viewTreeObserver.removeOnGlobalLayoutListener(this)
                    if (labels.none { it.width == 0 }) sameLabelSize(root)
                }
            })
            return
        }
        val dm = root.resources.displayMetrics
        val minPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, dm)
        val paint = android.text.TextPaint(labels[0].paint)
        // laid out for real, so Arabic, Hindi or Thai letters (taller than Latin ones) are measured right
        fun layout(l: TextView, px: Float): android.text.StaticLayout {
            paint.textSize = px
            val w = l.width - l.paddingLeft - l.paddingRight
            return android.text.StaticLayout.Builder.obtain(l.text, 0, l.text.length, paint, w)
                .setIncludePad(false).setUseLineSpacingFromFallbacks(true).build()
        }
        fun fits(l: TextView, px: Float): Boolean {
            val it = layout(l, px)
            val words = if (l.maxLines >= 2) l.text.split(' ') else listOf(l.text.toString())
            return it.lineCount <= l.maxLines && it.height <= l.height - l.paddingTop - l.paddingBottom &&
                words.all { word -> paint.measureText(word) <= it.width }  // never break inside a word
        }
        var best = Float.MAX_VALUE
        for (l in labels) {
            var lo = minPx
            // the tile's auto-size maximum is the most it may use
            val max = if (l.autoSizeTextType != TextView.AUTO_SIZE_TEXT_TYPE_NONE) l.autoSizeMaxTextSize.toFloat() else l.textSize
            var hi = maxOf(minPx, max)
            if (!fits(l, lo)) { best = minOf(best, lo); continue }
            repeat(12) { val mid = (lo + hi) / 2; if (fits(l, mid)) lo = mid else hi = mid }
            best = minOf(best, lo)
        }
        for (l in labels) {
            l.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE)
            l.setTextSize(TypedValue.COMPLEX_UNIT_PX, best)
        }
        // one height for the names under the icons, so the icons line up too
        val under = labels.filter { it.layoutParams.height > 0 }
        val tallest = under.maxOfOrNull { layout(it, best).height + it.paddingTop + it.paddingBottom } ?: return
        for (l in under) l.layoutParams = l.layoutParams.apply { height = maxOf(tallest, dp(l.context, 34)) }
    }

    fun setScale(ctx: Context, value: Float) {
        ctx.getSharedPreferences("elder", Context.MODE_PRIVATE).edit().putFloat("text_scale", value).apply()
    }

    fun dp(ctx: Context, value: Int): Int =
        (value * ctx.resources.displayMetrics.density + 0.5f).toInt()

    fun rounded(ctx: Context, color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(ctx, radiusDp).toFloat()
        }

    /** [rounded] with the ink outline every card and button has. */
    fun outlined(ctx: Context, color: Int, radiusDp: Int = 20): GradientDrawable =
        rounded(ctx, color, radiusDp).apply { setStroke(dp(ctx, 3), INK) }

    /** Outlined background that visibly changes while pressed (taps need feedback). */
    fun pressable(ctx: Context, color: Int, radiusDp: Int = 20): RippleDrawable =
        RippleDrawable(
            ColorStateList.valueOf(if (onColor(color) == Color.WHITE) 0x40FFFFFF else 0x333A2418),
            outlined(ctx, color, radiusDp),
            rounded(ctx, Color.WHITE, radiusDp)
        )

    /** Text colour that reads on [bg]. */
    fun onColor(bg: Int): Int = if (Color.luminance(bg) < 0.35f) Color.WHITE else INK

    fun matchWrap(topDp: Int = 0, ctx: Context? = null): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).also {
            if (ctx != null) it.setMargins(0, dp(ctx, topDp), 0, 0)
        }

    /** A full screen: title on top, [body] filling the middle, then the pinned [buttons]. */
    fun page(ctx: Context, title: CharSequence?, body: View, vararg buttons: View): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(PAPER)
            setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 12))
            if (title != null) addView(title(ctx, title), matchWrap())
            addView(body, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            for (b in buttons) addView(b, matchWrap(10, ctx))
        }

    /** Vertical scrolling without a bar: it would run over the card edges, and a cut-off row already says "more". */
    fun scroll(ctx: Context, content: View, fill: Boolean = false): android.widget.ScrollView =
        android.widget.ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            isFillViewport = fill
            addView(content)
        }

    fun homeButton(activity: Activity): Button =
        bigButton(activity, activity.getString(R.string.home), INK, 28f, 80) { activity.finish() }

    fun title(ctx: Context, value: CharSequence): TextView =
        text(ctx, value, 29f, INK, true).apply {
            gravity = Gravity.START
            setPadding(dp(ctx, 6), 0, dp(ctx, 6), dp(ctx, 8))
        }

    fun sectionTitle(ctx: Context, value: CharSequence): TextView =
        text(ctx, value, 18f, Color.parseColor("#FFA83A25"), true).apply {
            gravity = Gravity.START
            setPadding(dp(ctx, 8), dp(ctx, 16), dp(ctx, 8), dp(ctx, 4))
        }

    fun note(ctx: Context, value: CharSequence): TextView =
        text(ctx, value, 18f, SOFT).apply {
            gravity = Gravity.START
            setLineSpacing(dp(ctx, 3).toFloat(), 1f)
            setPadding(dp(ctx, 6), 0, dp(ctx, 6), dp(ctx, 10))
        }

    fun madeBy(ctx: Context): TextView =
        text(ctx, ctx.getString(R.string.made_by), 16f, SOFT).apply { setPadding(0, dp(ctx, 20), 0, dp(ctx, 8)) }

    /** An outlined card holding [rows] with a thin line between them. */
    fun group(ctx: Context, rows: List<View>): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = outlined(ctx, CARD)
        setPadding(dp(ctx, 3), dp(ctx, 3), dp(ctx, 3), dp(ctx, 3))
        clipToOutline = true
        rows.forEachIndexed { i, row ->
            if (i > 0) addView(View(ctx).apply { setBackgroundColor(LINE) }, LinearLayout.LayoutParams(MATCH_PARENT, dp(ctx, 2)))
            addView(row, matchWrap())
        }
    }

    /** One line of a [group]: icon, label (with a smaller [sub] line), and a [value] or [end] view on the right. */
    fun row(
        ctx: Context,
        label: CharSequence,
        value: CharSequence? = null,
        sub: CharSequence? = null,
        icon: Drawable? = null,
        iconTint: Int? = null,
        end: View? = null,
        onClick: (() -> Unit)? = null
    ): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(ctx, 62)
        setPadding(dp(ctx, 14), dp(ctx, 8), dp(ctx, 14), dp(ctx, 8))
        if (icon != null) addView(ImageView(ctx).apply {
            setImageDrawable(icon)
            if (iconTint != null) setColorFilter(iconTint)
        }, LinearLayout.LayoutParams(dp(ctx, 40), dp(ctx, 40)).also { it.marginEnd = dp(ctx, 14) })
        addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(ctx, label, 21f, INK, true).apply { gravity = Gravity.START; textAlignment = View.TEXT_ALIGNMENT_VIEW_START })
            if (!sub.isNullOrEmpty()) addView(text(ctx, sub, 17f, SOFT).apply { gravity = Gravity.START; textAlignment = View.TEXT_ALIGNMENT_VIEW_START })
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        if (value != null) addView(text(ctx, value, 18f, SOFT, true).apply {
            maxWidth = dp(ctx, 150)
            gravity = Gravity.END
        }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).also { it.marginStart = dp(ctx, 10) })
        if (end != null) addView(end, LinearLayout.LayoutParams(dp(ctx, 40), dp(ctx, 40)).also { it.marginStart = dp(ctx, 10) })
        if (onClick != null) {
            background = RippleDrawable(ColorStateList.valueOf(0x333A2418), null, rounded(ctx, Color.WHITE, 0))
            setOnClickListener { onClick() }
        }
    }

    /** The app's own tick box; the row around it takes the tap. */
    fun tick(ctx: Context, on: Boolean): android.widget.CheckBox = android.widget.CheckBox(ctx).apply {
        setButtonDrawable(R.drawable.tick)
        background = null
        isChecked = on
        isClickable = false
        isFocusable = false
    }

    /** A row with a tick box; [onChange] gets the new state. */
    fun tickRow(ctx: Context, label: CharSequence, on: Boolean, sub: CharSequence? = null, icon: Drawable? = null,
                iconTint: Int? = null, onChange: (Boolean) -> Unit): LinearLayout {
        val box = tick(ctx, on)
        return row(ctx, label, sub = sub, icon = icon, iconTint = iconTint, end = box) {
            box.isChecked = !box.isChecked
            onChange(box.isChecked)
        }
    }

    /** Tick rows for the built-in tiles (call, contacts, …). */
    fun builtInTiles(ctx: Context, store: TileStore): LinearLayout = group(ctx, TileStore.BUILT_IN.map { id ->
        val (icon, color) = when (id) {
            "call" -> R.drawable.ic_tile_call to GREEN
            "contacts" -> R.drawable.ic_tile_contacts to BLUE
            "calls" -> R.drawable.ic_tile_recent to GREEN
            "camera" -> R.drawable.ic_tile_camera to BROWN
            else -> R.drawable.ic_tile_messages to PURPLE
        }
        tickRow(ctx, builtInLabel(ctx, id), store.visible(id), icon = ctx.getDrawable(icon), iconTint = color) { store.setVisible(id, it) }
    })

    fun builtInLabel(ctx: Context, id: String): String = ctx.getString(
        when (id) {
            "call" -> R.string.tile_call
            "contacts" -> R.string.tile_contacts
            "calls" -> R.string.tile_calls
            "camera" -> R.string.tile_camera
            else -> R.string.tile_messages
        }
    )

    fun text(
        ctx: Context,
        value: CharSequence,
        sizeSp: Float,
        color: Int = INK,
        bold: Boolean = false
    ): TextView = TextView(ctx).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp * scale(ctx))
        setTextColor(color)
        gravity = Gravity.CENTER
        if (bold) typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        // phone numbers keep their order ("+995…") in Arabic, Hebrew, Persian and Urdu too
        if (value.isNotEmpty() && value.all { it.isDigit() || it in "+ ()-" }) textDirection = View.TEXT_DIRECTION_LTR
    }

    /**
     * A home screen tile: icon and name, stacked, or side by side when [wide].
     * [icon] is tinted with [color], or white on [color] when [filled]; app logos keep their own colours.
     * The whole tile is the target; the label is in contentDescription too.
     */
    fun tile(
        ctx: Context,
        label: String,
        color: Int,
        icon: Drawable?,
        ownIcon: Boolean,
        filled: Boolean,
        wide: Boolean,
        onClick: () -> Unit
    ): View = LinearLayout(ctx).apply {
        orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        isClickable = true
        isFocusable = false
        contentDescription = label
        setOnClickListener { if (firstTap()) { Speech.say(ctx, label); onClick() } }
        background = pressable(ctx, if (filled) color else CARD)
        val iconView = ImageView(ctx).apply {
            setImageDrawable(icon)
            scaleType = if (wide) ImageView.ScaleType.FIT_END else ImageView.ScaleType.FIT_CENTER
            if (ownIcon) setColorFilter(if (filled) Color.WHITE else color)
        }
        val name = text(ctx, label, 24f, if (filled) Color.WHITE else INK, true).apply {
            // Several words may wrap to 2 lines; a single word stays on 1 so it never splits.
            maxLines = if (!wide && ' ' in label.trim()) 2 else 1
            setAutoSizeTextTypeUniformWithConfiguration(
                14, (28 * scale(ctx)).toInt(), 1, TypedValue.COMPLEX_UNIT_SP
            )
            includeFontPadding = false  // the measured height is the real one, so letters like g are never cut
            tag = TILE_LABEL
        }
        if (wide) {
            // icon and name share the middle of the row
            setPadding(dp(ctx, 12), dp(ctx, 12), dp(ctx, 12), dp(ctx, 12))
            addView(iconView, LinearLayout.LayoutParams(0, MATCH_PARENT, 0.62f).also { it.marginEnd = dp(ctx, 14) })
            name.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            addView(name, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        } else {
            setPadding(dp(ctx, 10), dp(ctx, 10), dp(ctx, 10), dp(ctx, 8))
            addView(iconView, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            name.setPadding(0, dp(ctx, 2), 0, 0)
            addView(name, LinearLayout.LayoutParams(MATCH_PARENT, dp(ctx, if (name.maxLines == 2) 64 else 44)))
        }
    }

    /** Photo or first letter in a circle. The colour comes from the name, so a person looks the same everywhere. */
    fun avatar(ctx: Context, name: String, photo: Drawable?, sizeDp: Int): View {
        if (photo != null) return ImageView(ctx).apply {
            setImageDrawable(photo)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = outlined(ctx, CARD, sizeDp)
            foreground = outlined(ctx, Color.TRANSPARENT, sizeDp)
            clipToOutline = true
        }
        val colors = listOf(TERRACOTTA, BLUE, GREEN, PURPLE, BROWN)
        val color = colors[Math.floorMod(name.hashCode(), colors.size)]
        // a bare number has no useful first letter
        val letter = name.trim().firstOrNull()?.takeIf { it.isLetter() }
        return TextView(ctx).apply {
            background = outlined(ctx, color, sizeDp)
            gravity = Gravity.CENTER
            includeFontPadding = false
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, sizeDp * 0.5f)
            // Georgian capitals (Mtavruli) are missing from older phones: keep those letters as they are
            text = letter?.let { if (it.code in 0x10A0..0x10FF) it.toString() else it.uppercase() } ?: "#"
        }
    }

    /** "today 16:12", "yesterday 9:00 AM", "2 days ago …": words instead of "20.11 08:58" */
    fun whenText(ctx: Context, ms: Long): String {
        val day = android.text.format.DateUtils.getRelativeTimeSpanString(
            ms, System.currentTimeMillis(), android.text.format.DateUtils.DAY_IN_MILLIS
        ).toString().let { d -> if (d.any(Char::isDigit)) d else d.lowercase() }
        return day + " " + android.text.format.DateFormat.getTimeFormat(ctx).format(java.util.Date(ms))
    }

    /** A person in a list: avatar, name, and a line below (number, or when they called). */
    fun person(ctx: Context, name: String, sub: String, subColor: Int = SOFT, onClick: () -> Unit): View =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pressable(ctx, CARD)
            minimumHeight = dp(ctx, 100)
            setPadding(dp(ctx, 14), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10))
            contentDescription = "$name, $sub"
            isFocusable = false
            setOnClickListener { if (firstTap()) { Speech.say(ctx, name); onClick() } }
            addView(avatar(ctx, name, null, 60), LinearLayout.LayoutParams(dp(ctx, 60), dp(ctx, 60)))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(ctx, name, 25f, INK, true).apply { gravity = Gravity.START; maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
                addView(text(ctx, sub, 19f, subColor, subColor != SOFT).apply { gravity = Gravity.START; maxLines = 2 })
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).also { it.marginStart = dp(ctx, 14) })
        }

    fun bigButton(
        ctx: Context,
        label: CharSequence,
        bg: Int,
        sizeSp: Float = 28f,
        heightDp: Int = 80,
        onClick: (() -> Unit)? = null
    ): Button = Button(ctx).apply {
        text = label
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp * scale(ctx))
        setTextColor(onColor(bg))
        typeface = Typeface.DEFAULT_BOLD
        background = pressable(ctx, bg)
        stateListAnimator = null
        isFocusable = false
        minHeight = dp(ctx, heightDp)
        minimumHeight = dp(ctx, heightDp)
        setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 8))
        if (onClick != null) setOnClickListener { onClick() }
    }

    /** Phone keys, filling the space they get. Holding 0 gives +. */
    fun keypad(ctx: Context, onKey: (Char) -> Unit): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR  // 1 2 3 also in Arabic and Hebrew
        for (line in listOf("123", "456", "789", "*0#")) addView(LinearLayout(ctx).apply {
            for (key in line) addView(bigButton(ctx, key.toString(), CARD, 38f, 48) { onKey(key) }.apply {
                if (key == '0') setOnLongClickListener { onKey('+'); true }
            }, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).also { val m = dp(ctx, 4); it.setMargins(m, m, m, m) })
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }

    /** The last question on screen. A shaky double tap must not leave a second one underneath: the new one replaces it. */
    private var shown = java.lang.ref.WeakReference<Dialog>(null)

    private fun Dialog.showAlone() {
        try { shown.get()?.dismiss() } catch (e: IllegalArgumentException) { /* its screen is already gone */ }
        shown = java.lang.ref.WeakReference(this)
        show()
    }

    private var lastTap = 0L

    /** False for the second tap of a shaky double tap, which would open the same screen twice. */
    private fun firstTap(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        return (now - lastTap > 600).also { if (it) lastTap = now }
    }

    /** A question or message that takes the whole screen: [middle] centred, [buttons] pinned below. */
    private fun fullScreen(activity: Activity, bg: Int, middle: List<View>, buttons: List<View>): Dialog {
        val ctx = activity
        val dialog = Dialog(ctx, R.style.Theme_Elder)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(ctx, 8), dp(ctx, 12), dp(ctx, 8), dp(ctx, 12))
            for (v in middle) addView(v, v.layoutParams ?: matchWrap(10, ctx))
        }
        // scrolls only when very large text leaves no room
        val scroll = scroll(ctx, box, true)
        val root = page(ctx, null, scroll, *buttons.toTypedArray())
        root.setBackgroundColor(bg)
        dialog.setContentView(root)
        dialog.window?.apply {
            statusBarColor = bg
            navigationBarColor = bg
            if (onColor(bg) == Color.WHITE) decorView.systemUiVisibility = 0  // light icons on a dark screen
        }
        return dialog
    }

    /** [question] with an enormous Yes / No; [who] adds that person's circle above it. */
    fun confirm(activity: Activity, question: String, subtitle: String? = null, who: String? = null, photo: Drawable? = null, onYes: () -> Unit) {
        val ctx = activity
        Speech.say(ctx, question)
        val middle = mutableListOf<View>()
        if (who != null) middle += avatar(ctx, who, photo, 140).apply {
            layoutParams = LinearLayout.LayoutParams(dp(ctx, 140), dp(ctx, 140))
        }
        middle += text(ctx, question, 34f, INK, true)
        if (!subtitle.isNullOrEmpty()) middle += text(ctx, subtitle, 23f, SOFT)
        val yes = bigButton(ctx, ctx.getString(R.string.yes), GREEN, 34f, 124)
        val no = bigButton(ctx, ctx.getString(R.string.no), CARD, 34f, 104)
        val dialog = fullScreen(ctx, PAPER, middle, listOf(yes, no))
        yes.setOnClickListener {
            dialog.dismiss()
            onYes()
        }
        no.setOnClickListener { dialog.dismiss() }
        dialog.showAlone()
    }

    /** Big countdown with one CANCEL button; [onDone] runs when it reaches 0 unless cancelled. */
    fun countdown(activity: Activity, seconds: Int, label: (Int) -> String, onDone: () -> Unit) {
        val ctx = activity
        val title = text(ctx, label(seconds), 30f, Color.WHITE, true)
        val number = TextView(ctx).apply {
            text = seconds.toString()
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 170f)
            includeFontPadding = false
        }
        val cancel = bigButton(ctx, ctx.getString(R.string.sos_cancel), CARD, 40f, 170)
        val dialog = fullScreen(ctx, RED, listOf(title, number), listOf(cancel))
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        var left = seconds
        val tick = object : Runnable {
            override fun run() {
                if (!dialog.isShowing || activity.isFinishing) return
                left--
                if (left <= 0) {
                    dialog.dismiss()
                    onDone()
                    return
                }
                title.text = label(left)
                number.text = left.toString()
                handler.postDelayed(this, 1000)
            }
        }
        // Back or CANCEL stops the countdown.
        dialog.setOnDismissListener { handler.removeCallbacks(tick) }
        cancel.setOnClickListener { dialog.dismiss() }
        dialog.showAlone()
        Speech.say(ctx, label(seconds))
        handler.postDelayed(tick, 1000)
    }

    /** Big "this needs a person" message with one big dismissal button. */
    fun info(activity: Activity, message: String) {
        val ok = bigButton(activity, activity.getString(R.string.close), INK, 30f, 104)
        val dialog = fullScreen(activity, PAPER, listOf(text(activity, message, 30f, INK, true)), listOf(ok))
        ok.setOnClickListener { dialog.dismiss() }
        dialog.showAlone()
    }
}
