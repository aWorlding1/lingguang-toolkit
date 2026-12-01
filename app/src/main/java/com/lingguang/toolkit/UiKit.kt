package com.lingguang.toolkit

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.setPadding
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.progressindicator.LinearProgressIndicator

/**
 * UiKit 2.0 (v1.8.0) — the design system, one place for the whole
 * app's look. This is the fix for the "UI is garbage" complaint:
 * before v1.8.0 every screen was a stack of default Buttons in
 * programmatic LinearLayouts (v1.1.0's "Material 3" was mostly a
 * color change — the structure never changed). Now every screen
 * goes through here or the styles in res/values/styles.xml:
 *
 *  - cards: MaterialCardView, 20dp corners, real elevation, surface
 *    colors that are intentional in BOTH light and dark mode;
 *  - buttons: filled CTA / tonal / outlined / text (MaterialButton),
 *    never the default gray Button;
 *  - type scale: display / headline / title / section / body / label
 *    (styles.xml), no more every TextView at 13–14sp;
 *  - spacing: 8dp grid, 16dp screen padding, gaps between sections;
 *  - status: green/amber/red/blue chips + colors, used the same way
 *    on every screen (OK / WARN / BAD / INFO);
 *  - bottom navigation for the four main sections; deep screens get
 *    a proper app bar with back.
 *
 * The old helper names (column / scroll / title / heading / body /
 * button / row / simpleScreen) keep their signatures so existing
 * call sites keep working — they just look different now.
 */
object UiKit {

    /** dp → px (the old code passed raw 32s as pixels; 2.0 uses real dp). */
    fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------ layout

    /** Screen column: 16dp padding, 8dp-grid spacing between children. */
    fun column(context: Context): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setPadding(context.dp(16))
        }

    fun scroll(context: Context, child: LinearLayout): ScrollView =
        ScrollView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            addView(child)
        }

    fun row(context: Context, vararg views: android.view.View): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            views.forEach { addView(it) }
        }

    fun divider(context: Context): android.view.View =
        android.view.View(context).apply {
            setBackgroundColor(
                ContextCompat.getColor(context, android.R.color.darker_gray),
            )
            alpha = 0.35f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 2,
            ).apply { topMargin = 24; bottomMargin = 24 }
        }

    // ------------------------------------------------------------ type

    fun title(context: Context, text: String): TextView =
        TextView(context).apply {
            this.text = text
            setTextAppearance(R.style.TextAppearance_Toolkit_Headline)
        }

    fun heading(context: Context, text: String): TextView =
        TextView(context).apply {
            this.text = text
            setTextAppearance(R.style.TextAppearance_Toolkit_Section)
            setPadding(0, 28, 0, 6)
        }

    /** A section header inside a screen (15sp bold + 16dp top gap). */
    fun sectionTitle(context: Context, text: String): TextView =
        TextView(context).apply {
            this.text = text
            setTextAppearance(R.style.TextAppearance_Toolkit_Section)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = 32; bottomMargin = 12 }
        }

    fun body(context: Context, text: String): TextView =
        TextView(context).apply {
            this.text = text
            setTextAppearance(R.style.TextAppearance_Toolkit_Body)
        }

    fun label(context: Context, text: String): TextView =
        TextView(context).apply {
            this.text = text
            setTextAppearance(R.style.TextAppearance_Toolkit_Label)
        }

    // ------------------------------------------------------------ cards

    /** A standard card: 20dp corners, elevation, surface color. */
    fun card(context: Context): MaterialCardView =
        MaterialCardView(context).apply {
            radius = context.resources.getDimension(R.dimen.card_corner)
            cardElevation = context.resources.getDimension(R.dimen.spacing_xs)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = 16 }
            setContentPadding(context.dp(16), context.dp(16), context.dp(16), context.dp(16))
        }

    /** A tinted card (violet or gold container) for hero/service cards. */
    fun tintedCard(context: Context, violet: Boolean): MaterialCardView =
        card(context).apply {
            cardElevation = 0f
            val bg = if (violet) {
                com.google.android.material.color.MaterialColors.getColor(
                    context, com.google.android.material.R.attr.colorPrimaryContainer, 0,
                )
            } else {
                com.google.android.material.color.MaterialColors.getColor(
                    context, com.google.android.material.R.attr.colorSecondaryContainer, 0,
                )
            }
            setCardBackgroundColor(bg)
        }

    // ------------------------------------------------------------ buttons

    /** Primary filled button (violet). */
    fun button(context: Context, text: String, onClick: () -> Unit): MaterialButton =
        filledButton(context, text, onClick)

    fun filledButton(context: Context, text: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(context, null, R.style.Widget_Toolkit_Button_Filled).apply {
            this.text = text
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = 24 }
        }

    /** The hero CTA: full-width, 56dp, pill corners, 16sp bold. */
    fun ctaButton(context: Context, text: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(context, null, R.style.Widget_Toolkit_Button_Cta).apply {
            this.text = text
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = 24 }
        }

    fun tonalButton(context: Context, text: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(context, null, R.style.Widget_Toolkit_Button_Tonal).apply {
            this.text = text
            setOnClickListener { onClick() }
        }

    fun outlinedButton(context: Context, text: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(context, null, R.style.Widget_Toolkit_Button_Outlined).apply {
            this.text = text
            setOnClickListener { onClick() }
        }

    fun textButton(context: Context, text: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(context, null, R.style.Widget_Toolkit_Button_Text).apply {
            this.text = text
            setOnClickListener { onClick() }
        }

    /** A small action button for list rows (wrap content, no top margin). */
    fun smallButton(context: Context, text: String, tonal: Boolean, onClick: () -> Unit): MaterialButton {
        val style = if (tonal) R.style.Widget_Toolkit_Button_Tonal
        else R.style.Widget_Toolkit_Button_Outlined
        return MaterialButton(context, null, style).apply {
            this.text = text
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { marginEnd = 12 }
        }
    }

    // ------------------------------------------------------------ chips + status

    enum class Status { OK, WARN, BAD, INFO }

    /** A status chip: green / amber / red / blue, same on every screen. */
    fun statusChip(context: Context, text: String, status: Status): Chip {
        val (bgRes, fgRes) = when (status) {
            Status.OK -> R.color.status_success_bg to R.color.status_success
            Status.WARN -> R.color.status_warning_bg to R.color.status_warning
            Status.BAD -> R.color.status_error_bg to R.color.status_error
            Status.INFO -> R.color.status_info_bg to R.color.status_info
        }
        return Chip(context).apply {
            this.text = text
            isClickable = false
            isCheckable = false
            chipBackgroundColor = ColorStateList.valueOf(ContextCompat.getColor(context, bgRes))
            setTextColor(ContextCompat.getColor(context, fgRes))
            chipStrokeWidth = 0f
        }
    }

    /** A choice chip for ChipGroups (targetSdk / orientation / concurrency). */
    fun choiceChip(context: Context, id: Int, text: String): Chip =
        Chip(context, null, R.style.Widget_Toolkit_Chip_Choice).apply {
            this.id = id
            this.text = text
            isCheckable = true
            isChecked = false
        }

    // ------------------------------------------------------------ progress + states

    fun progressBar(context: Context): LinearProgressIndicator =
        LinearProgressIndicator(context).apply {
            isIndeterminate = true
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = 24 }
        }

    /**
     * Empty state: big icon + one title line + one hint line + an
     * optional action. Used wherever a list can be empty instead of
     * leaving a blank screen.
     */
    fun emptyState(
        context: Context,
        iconRes: Int,
        titleText: String,
        hintText: String,
        actionText: String? = null,
        onAction: (() -> Unit)? = null,
    ): LinearLayout {
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(context.dp(16), context.dp(24), context.dp(16), context.dp(24))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
        col.addView(ImageView(context).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(
                com.google.android.material.color.MaterialColors.getColor(
                    context, com.google.android.material.R.attr.colorOnSurfaceVariant, 0,
                ),
            )
            layoutParams = LinearLayout.LayoutParams(96, 96)
        })
        col.addView(TextView(context).apply {
            text = titleText
            setTextAppearance(R.style.TextAppearance_Toolkit_Title)
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 0)
        })
        col.addView(TextView(context).apply {
            text = hintText
            setTextAppearance(R.style.TextAppearance_Toolkit_Label)
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 0)
        })
        if (actionText != null && onAction != null) {
            col.addView(tonalButton(context, actionText, onAction).apply {
                layoutParams = (layoutParams as LinearLayout.LayoutParams).apply {
                    topMargin = 32
                    gravity = Gravity.CENTER_HORIZONTAL
                }
            })
        }
        return col
    }

    // ------------------------------------------------------------ screens

    /**
     * A screen that is just a scrollable column under a proper app
     * bar (MaterialToolbar with title + back). Returns the column to
     * fill. Deep screens use this; the main screen has its own
     * layout with the bottom navigation.
     */
    fun AppCompatActivity.simpleScreen(titleText: String): LinearLayout {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        val toolbar = MaterialToolbar(this).apply {
            title = titleText
            setTitleTextAppearance(this@simpleScreen, R.style.TextAppearance_Toolkit_Title)
            setNavigationIcon(R.drawable.ic_back)
            setNavigationOnClickListener { finish() }
        }
        root.addView(toolbar)
        val col = column(this)
        root.addView(scroll(this, col).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0, 1f,
            )
        })
        setContentView(root)
        supportActionBar?.title = titleText
        return col
    }

}
