package dev.synapsecloud.synapse.notices

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.TextView

/** The licences of what is built into the app. */
open class LicensesActivity : Activity() {
    protected open fun first(): String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val section = intent.getIntExtra(SECTION, NONE)
        val list = ListView(this)

        if (section == NONE) {
            showIndex(list)
        } else {
            showText(list, sections()[section])
        }

        setContentView(list)
        keepClearOfTheSystem(list)
    }

    private fun sections(): List<String> {
        val built = assets.open("open-source-notices.txt").bufferedReader().use { it.readText() }
        val added = first().takeIf(String::isNotBlank)?.let { "PRoot and talloc\n\n$it" }

        return listOfNotNull(added) + built.split('\u001e').filter(String::isNotBlank)
    }

    private fun showIndex(list: ListView) {
        val names = sections().map { it.substringBefore("\n\n").replace("\n", ", ") }

        list.adapter = Names(names)
        list.setOnItemClickListener { _, _, position, _ ->
            startActivity(Intent(this, javaClass).putExtra(SECTION, position))
        }
    }

    private fun showText(list: ListView, section: String) {
        list.adapter = Paragraphs(section.split(Regex("\\n\\s*\\n")).filter(String::isNotBlank))
        list.divider = null
        list.selector = getDrawable(android.R.color.transparent)
    }

    private inner class Names(names: List<String>) :
        ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, names) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = super.getView(position, convertView, parent) as TextView

            view.textSize = 14f
            view.maxLines = 2
            view.ellipsize = TextUtils.TruncateAt.END

            return view
        }
    }

    private inner class Paragraphs(paragraphs: List<String>) :
        ArrayAdapter<String>(this, android.R.layout.simple_list_item_1, paragraphs) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = super.getView(position, convertView, parent) as TextView
            val space = (resources.displayMetrics.density * 16).toInt()

            view.minHeight = 0
            view.textSize = 13f
            view.setPadding(space, space / 2, space, space / 2)

            return view
        }
    }

    private companion object {
        const val SECTION = "section"
        const val NONE = -1
    }

    @Suppress("DEPRECATION")
    private fun keepClearOfTheSystem(view: View) {
        view.setOnApplyWindowInsetsListener { root, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val edges = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())

                root.setPadding(edges.left, edges.top, edges.right, edges.bottom)
            } else {
                root.setPadding(
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,
                    insets.systemWindowInsetBottom,
                )
            }

            insets
        }
    }
}
