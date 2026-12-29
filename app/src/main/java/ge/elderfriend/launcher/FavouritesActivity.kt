package ge.elderfriend.launcher

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

/** The people the caregiver pinned, two per row: photo (or first letter) and name; tapping one asks before calling. */
class FavouritesActivity : ElderActivity() {

    override fun onResume() {
        super.onResume()
        val gap = Ui.dp(this, 5)
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (pair in Favourites.list(this).chunked(2)) {
            val row = LinearLayout(this)
            for (fav in pair) row.addView(card(fav), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).also {
                it.setMargins(gap, gap, gap, gap)
            })
            // a few people fill the screen; more than that keep a big size and scroll
            row.minimumHeight = Ui.dp(this, 190)
            rows.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        setContentView(Ui.page(this, getString(R.string.tile_favourites),
            Ui.scroll(this, rows, true), Ui.homeButton(this)))
    }

    private fun card(fav: Favourites.Fav): View = LinearLayout(this).apply {
        val photo = Favourites.photo(context, fav)
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = Ui.pressable(context, Ui.CARD)
        contentDescription = "${fav.name}, ${fav.number}"
        val pad = Ui.dp(context, 10)
        setPadding(pad, pad, pad, pad)
        addView(Ui.avatar(context, fav.name, photo, 108), LinearLayout.LayoutParams(Ui.dp(context, 108), Ui.dp(context, 108)))
        addView(Ui.text(context, fav.name, 25f, Ui.INK, true).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, Ui.matchWrap(8, context))
        setOnClickListener {
            Speech.say(context, fav.name)
            Ui.confirm(this@FavouritesActivity, getString(R.string.confirm_call, fav.name), fav.number, fav.name, photo) {
                Apps.call(this@FavouritesActivity, fav.number)
            }
        }
    }
}
