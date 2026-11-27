package io.github.xiiiblue.hivemobile

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView

internal class EnvironmentUi(private val activity: Activity) {
    val backgroundColor = 0xfff5f5f7.toInt()
    private val ink = 0xff202229.toInt()
    private val muted = 0xff626673.toInt()
    private val line = 0xffe4e5ea.toInt()
    private val field = 0xfff1f2f5.toInt()
    private val accent = 0xff806018.toInt()
    private val highlighted = 0xfffff8e7.toInt()
    private val highlightBorder = 0xffefdca8.toInt()

    fun management(
        entries: List<Environment>,
        currentId: String?,
        onBack: (() -> Unit)?,
        onAdd: () -> Unit,
        onOpen: (Environment) -> Unit,
        onEdit: (Environment) -> Unit,
        onRemove: (Environment) -> Unit,
    ): View = column().apply {
        val heading = row().apply {
            setPadding(dp(20), dp(8), dp(20), dp(5))
            onBack?.let { addView(iconButton(R.drawable.ic_environment_back, "返回工作台", it)) }
            addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
            addView(action("添加环境", primary = true, iconResource = R.drawable.ic_environment_add, onClick = onAdd))
        }
        addView(heading)
        addView(text("环境管理", 30, bold = true).apply {
            setPadding(dp(22), dp(5), dp(22), dp(18))
        })

        val cards = column().apply {
            setPadding(dp(20), 0, dp(20), dp(24))
            if (entries.isEmpty()) {
                addView(text("添加团队提供的HiveOS工作台地址。", 15, color = muted).apply {
                    background = shape(Color.WHITE, 18, line)
                    setPadding(dp(18), dp(19), dp(18), dp(19))
                }, LinearLayout.LayoutParams(-1, -2))
            }
            entries.forEach { entry ->
                val menu = iconButton(R.drawable.ic_environment_more, "${entry.name}的更多操作") {}
                menu.setOnClickListener {
                    PopupMenu(activity, menu, Gravity.END).apply {
                        this.menu.add(0, 1, 0, "编辑环境")
                        this.menu.add(0, 2, 1, "移除环境")
                        setOnMenuItemClickListener { item ->
                            if (item.itemId == 1) onEdit(entry) else onRemove(entry)
                            true
                        }
                        show()
                    }
                }
                addView(card(entry, entry.id == currentId, menu) { onOpen(entry) }, cardSlot())
            }
        }
        addView(ScrollView(activity).apply {
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            addView(cards)
        }, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    fun switcher(entries: List<Environment>, current: Environment, open: (Environment) -> Unit, manage: () -> Unit) {
        val dialog = Dialog(activity)
        val content = sheet("切换环境")
        val cards = column().apply {
            entries.forEach { entry ->
                val selected = entry.id == current.id
                val indicator = if (selected) icon(R.drawable.ic_environment_check, accent) else null
                addView(card(entry, selected, indicator) {
                    dialog.dismiss()
                    if (!selected) open(entry)
                }, cardSlot())
            }
        }
        addScrollable(content, cards)
        content.addView(action("管理服务器", primary = false, onClick = {
            dialog.dismiss()
            manage()
        }), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
        present(dialog, content)
    }

    fun editor(
        old: Environment?,
        save: (String, String) -> Result<Environment>,
        open: (Environment) -> Unit,
    ) {
        val dialog = Dialog(activity)
        val content = sheet(if (old == null) "添加环境" else "编辑环境")
        val form = column()
        val name = input("环境名称", "例如：开发环境", old?.name.orEmpty(), InputType.TYPE_CLASS_TEXT)
        val address = input("工作台地址", "https://hive.example.com/", old?.address.orEmpty(),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val error = text("", 13, color = 0xffab2929.toInt()).apply {
            visibility = View.GONE
            setPadding(dp(2), dp(2), dp(2), dp(12))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        listOf("环境名称" to name, "工作台地址" to address).forEach { (title, editor) ->
            form.addView(text(title, 13, color = muted, bold = true).apply {
                labelFor = editor.id
                setPadding(dp(2), 0, dp(2), dp(7))
            })
            form.addView(editor, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        }
        form.addView(error)
        addScrollable(content, form)
        content.addView(row().apply {
            addView(action("取消", primary = false, onClick = dialog::dismiss), LinearLayout.LayoutParams(0, -2, 1f))
            addView(action("保存并连接", primary = true, onClick = {
                save(name.text.toString(), address.text.toString())
                    .onSuccess { entry -> dialog.dismiss(); open(entry) }
                    .onFailure { failure ->
                        error.text = failure.message ?: "无法保存环境。"
                        error.visibility = View.VISIBLE
                    }
            }), LinearLayout.LayoutParams(0, -2, 2f).apply { marginStart = dp(10) })
        })
        content.isFocusableInTouchMode = true
        content.requestFocus()
        present(dialog, content)
    }

    private fun card(entry: Environment, selected: Boolean, trailing: View?, open: () -> Unit): View =
        row().apply {
            minimumHeight = dp(76)
            setPadding(dp(12), dp(12), dp(8), dp(12))
            background = ripple(if (selected) highlighted else Color.WHITE, 18, if (selected) highlightBorder else line)
            val details = row().apply {
                minimumHeight = dp(52)
                setOnClickListener { open() }
                isFocusable = true
                contentDescription = "${entry.name}，${entry.address}${if (selected) "，当前环境" else ""}"
                accessibilityDelegate = buttonRole

                addView(icon(R.drawable.ic_environment_server, if (selected) accent else muted).apply {
                    background = shape(if (selected) 0xfff5e8be.toInt() else field, 12)
                    setPadding(dp(11), dp(11), dp(11), dp(11))
                }, LinearLayout.LayoutParams(dp(44), dp(44)))
                addView(column().apply {
                    addView(row().apply {
                        addView(text(entry.name, 16, bold = true).singleLine(), LinearLayout.LayoutParams(0, -2, 1f))
                        if (selected) {
                            addView(text("当前", 11, color = accent, bold = true).singleLine().apply {
                                background = shape(0xfff5e8be.toInt(), 10)
                                setPadding(dp(7), dp(3), dp(7), dp(3))
                            }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
                        }
                    })
                    addView(text(entry.address, 13, color = muted).singleLine().apply {
                        setPadding(0, dp(4), 0, 0)
                    })
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(12) })
            }
            addView(details, LinearLayout.LayoutParams(0, -2, 1f))
            if (trailing != null) {
                val size = if (trailing.isClickable) 48 else 22
                addView(trailing, LinearLayout.LayoutParams(dp(size), dp(size)).apply { marginStart = dp(5) })
            } else {
                setPadding(dp(12), dp(12), dp(14), dp(12))
            }
        }

    private fun sheet(title: String) = column().apply {
        background = GradientDrawable().apply {
            setColor(backgroundColor)
            val radius = dp(28).toFloat()
            cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
        }
        setPadding(dp(20), dp(10), dp(20), dp(18))
        addView(View(activity).apply {
            background = shape(0xffc9cbd2.toInt(), 3)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(34), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        addView(text(title, 23, bold = true).apply {
            setPadding(dp(2), dp(15), dp(2), dp(16))
        })
    }

    private fun addScrollable(content: LinearLayout, child: View) {
        val maxHeight = (activity.resources.displayMetrics.heightPixels * 0.42).toInt()
        content.addView(object : ScrollView(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val limit = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) maxHeight
                    else minOf(maxHeight, MeasureSpec.getSize(heightMeasureSpec))
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST))
            }
        }.apply {
            clipToPadding = false
            isVerticalScrollBarEnabled = false
            addView(child)
        }, LinearLayout.LayoutParams(-1, -2))
    }

    private fun present(dialog: Dialog, content: View) {
        dialog.setContentView(content)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(-1, -2)
            setGravity(Gravity.BOTTOM)
        }
    }

    private fun action(title: String, primary: Boolean, iconResource: Int? = null, onClick: () -> Unit) =
        row().apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            val color = if (primary) Color.WHITE else ink
            background = ripple(if (primary) ink else Color.WHITE, 15, if (primary) null else line)
            if (iconResource != null) {
                addView(icon(iconResource, color), LinearLayout.LayoutParams(dp(18), dp(18)).apply { marginEnd = dp(5) })
            }
            addView(text(title, 14, color = color, bold = true))
            contentDescription = title
            accessibilityDelegate = buttonRole
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun iconButton(resource: Int, description: String, onClick: () -> Unit) =
        icon(resource, ink).apply {
            contentDescription = description
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            accessibilityDelegate = buttonRole
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
            background = ripple(field, 15)
            setPadding(dp(13), dp(13), dp(13), dp(13))
            isFocusable = true
            setOnClickListener { onClick() }
        }

    private fun icon(resource: Int, tint: Int) = ImageView(activity).apply {
        setImageResource(resource)
        imageTintList = ColorStateList.valueOf(tint)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun input(title: String, placeholder: String, value: String, type: Int) = EditText(activity).apply {
        id = View.generateViewId()
        hint = placeholder
        contentDescription = title
        inputType = type
        setSingleLine()
        textSize = 15f
        setTextColor(ink)
        setHintTextColor(muted)
        setText(value)
        minHeight = dp(52)
        setPadding(dp(14), dp(7), dp(14), dp(7))
        background = shape(Color.WHITE, 14, line)
    }

    private fun text(value: String, size: Int, color: Int = ink, bold: Boolean = false) = TextView(activity).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun TextView.singleLine() = apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    private fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun cardSlot() = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) }
    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).toInt()

    private fun shape(fill: Int, radius: Int, border: Int? = null) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        border?.let { setStroke(dp(1), it) }
    }

    private fun ripple(fill: Int, radius: Int, border: Int? = null) =
        RippleDrawable(ColorStateList.valueOf(0x1c606572), shape(fill, radius, border), null)

    private val buttonRole = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = "android.widget.Button"
        }
    }
}
