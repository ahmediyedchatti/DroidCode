package com.shadowlord.codeide

import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.AbsListView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import io.github.rosemoe.sora.lang.completion.CompletionItemKind
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.component.DefaultCompletionLayout
import io.github.rosemoe.sora.widget.component.EditorAutoCompletion
import io.github.rosemoe.sora.widget.component.EditorCompletionAdapter
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

/** Gives the suggestion popup a VS Code / IntelliJ look. Call [install] once per editor. */
object CompletionStyle {
    fun install(editor: CodeEditor) {
        val completion = editor.getComponent(EditorAutoCompletion::class.java)
        completion.setLayout(VsCompletionLayout())
        completion.setAdapter(VsCompletionAdapter())
    }

    /** Border of the popup: the theme border, a little brighter so it shows on dark themes. */
    fun border(): Int = ColorUtils.blendARGB(Ui.BORDER, Ui.STRONG, 0.15f)

    /** Selected row: the accent colour at about a third strength over the popup background. */
    fun selected(): Int = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(Ui.ACCENT, 0x55), Ui.SIDE)
}

/** The popup frame: small rounded corners, a thin border, no loading bar. */
class VsCompletionLayout : DefaultCompletionLayout() {
    private var root: View? = null

    override fun inflate(context: Context): View {
        val v = super.inflate(context)
        root = v
        restyle()
        return v
    }

    override fun onApplyColorScheme(colorScheme: EditorColorScheme) {
        restyle()
    }

    /** The default shows a spinner row while suggestions load; hide it. */
    override fun setLoading(state: Boolean) {
        super.setLoading(false)
    }

    private fun restyle() {
        val v = root ?: return
        val ctx = v.context
        val radius = ctx.dp(6).toFloat()
        v.background = GradientDrawable().apply {
            setColor(Ui.SIDE)
            cornerRadius = radius
            setStroke(ctx.dp(1), CompletionStyle.border())
        }
        v.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        v.clipToOutline = true
        completionList.selector = ColorDrawable(Color.TRANSPARENT)
        completionList.overScrollMode = View.OVER_SCROLL_NEVER
    }
}

/** One compact row: a coloured kind tile, the label with the typed part highlighted, and a dim detail on the right. */
class VsCompletionAdapter : EditorCompletionAdapter() {

    private class Row(val inner: LinearLayout, val tile: TextView, val label: TextView, val desc: TextView)

    override fun getItemHeight(): Int = getContext().dp(30)

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?, isCurrentCursorPosition: Boolean): View {
        val ctx = getContext()
        val root = convertView as? FrameLayout ?: create(ctx)
        val row = root.tag as Row
        val item = getItem(position)

        val (letter, color) = kindStyle(item.kind)
        row.tile.text = letter
        row.tile.setTextColor(color)
        row.tile.background = ctx.rounded(ColorUtils.setAlphaComponent(color, 0x38), 4)

        val text = item.label?.toString().orEmpty()
        val styled = SpannableString(text)
        val typed = item.prefixLength.coerceIn(0, text.length)
        if (typed > 0) {
            styled.setSpan(ForegroundColorSpan(Ui.ACCENT), 0, typed, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            styled.setSpan(StyleSpan(Typeface.BOLD), 0, typed, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        row.label.text = styled
        row.label.setTextColor(if (isCurrentCursorPosition) Ui.STRONG else Ui.TEXT)

        val detail = item.desc?.toString().orEmpty()
        row.desc.text = detail
        row.desc.visibility = if (detail.isEmpty()) View.GONE else View.VISIBLE
        row.desc.setTextColor(if (isCurrentCursorPosition) Ui.TEXT else Ui.DIM)

        row.inner.background = if (isCurrentCursorPosition) ctx.rounded(CompletionStyle.selected(), 4) else null
        return root
    }

    private fun create(ctx: Context): FrameLayout {
        val tile = TextView(ctx).apply {
            textSize = 10f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        val label = TextView(ctx).apply {
            textSize = 13f
            typeface = Typeface.MONOSPACE
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val desc = TextView(ctx).apply {
            textSize = 11f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = ctx.dp(120)
        }
        val inner = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(ctx.dp(6), 0, ctx.dp(10), 0)
        }
        inner.addView(tile, LinearLayout.LayoutParams(ctx.dp(18), ctx.dp(18)))
        inner.addView(label, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = ctx.dp(8) })
        inner.addView(desc, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = ctx.dp(8) })

        return FrameLayout(ctx).apply {
            layoutParams = AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(30))
            setPadding(ctx.dp(3), ctx.dp(1), ctx.dp(3), ctx.dp(1))
            addView(inner, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            tag = Row(inner, tile, label, desc)
        }
    }

    /** Letter and colour of the tile for each kind of suggestion. */
    private fun kindStyle(kind: CompletionItemKind?): Pair<String, Int> = when (kind) {
        CompletionItemKind.Method, CompletionItemKind.Function, CompletionItemKind.Constructor ->
            "m" to Color.parseColor("#B180D7")
        CompletionItemKind.Field, CompletionItemKind.Property ->
            "f" to Color.parseColor("#75BEFF")
        CompletionItemKind.Variable, CompletionItemKind.Value ->
            "v" to Color.parseColor("#75BEFF")
        CompletionItemKind.Constant, CompletionItemKind.EnumMember ->
            "c" to Color.parseColor("#75BEFF")
        CompletionItemKind.Class, CompletionItemKind.Struct ->
            "C" to Color.parseColor("#EE9D28")
        CompletionItemKind.Interface ->
            "I" to Color.parseColor("#4EC9B0")
        CompletionItemKind.Enum ->
            "E" to Color.parseColor("#EE9D28")
        CompletionItemKind.Module, CompletionItemKind.File, CompletionItemKind.Folder, CompletionItemKind.Reference ->
            "M" to Color.parseColor("#9AA0A6")
        CompletionItemKind.TypeParameter ->
            "T" to Color.parseColor("#EE9D28")
        CompletionItemKind.Operator ->
            "o" to Color.parseColor("#9AA0A6")
        CompletionItemKind.Keyword ->
            "k" to Color.parseColor("#C586C0")
        CompletionItemKind.Snippet ->
            "s" to Color.parseColor("#7BC87F")
        else -> "a" to Color.parseColor("#9AA0A6")
    }
}
