package dev.synapsecloud.synapse.notices

import android.app.Activity
import android.os.Build
import android.os.Bundle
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

        val built = assets.open("open-source-notices.txt").bufferedReader().use { it.readText() }
        val paragraphs = "${first()}\n\n$built".split(Regex("\\n\\s*\\n")).filter(String::isNotBlank)
        val list = ListView(this)

        list.adapter = Paragraphs(paragraphs)
        list.divider = null
        list.selector = getDrawable(android.R.color.transparent)

        setContentView(list)
        keepClearOfTheSystem(list)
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
