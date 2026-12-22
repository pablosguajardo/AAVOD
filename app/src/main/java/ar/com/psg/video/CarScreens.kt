package ar.com.psg.video

import android.content.SharedPreferences
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.model.Action
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.ItemList
import androidx.car.app.model.SearchTemplate
import androidx.car.app.model.Toggle
import androidx.core.graphics.drawable.IconCompat
import java.net.URL

class SettingsScreen(ctx: CarContext, private val onGo: (String) -> Unit, private val onChanged: () -> Unit) : Screen(ctx) {
    override fun onGetTemplate(): ListTemplate {
        val list = ItemList.Builder()
        fun icon(id: Int) = CarIcon.Builder(IconCompat.createWithResource(carContext, id)).build()
        list.addItem(Row.Builder().setTitle(carContext.getString(R.string.go_to)).setImage(icon(R.drawable.ic_video_library)).setBrowsable(true)
            .setOnClickListener { screenManager.push(HomeMenuScreen(carContext, onGo)) }.build())
        CAR_SETTINGS.forEach { (key, img) ->
            val c = CHOICES.find { it.key == key }
            val row = Row.Builder().setImage(icon(img))
            if (c != null) {
                row.setTitle(carContext.getString(c.title)).addText(carContext.label(c, choice(carContext, c))).setBrowsable(true)
                    .setOnClickListener {
                        screenManager.push(ChoiceScreen(carContext, c) {
                            invalidate()
                            onChanged()
                        })
                    }
            } else {
                val f = FLAGS.first { it.key == key }
                row.setTitle(carContext.getString(f.title))
                    .setToggle(Toggle.Builder { on ->
                        setFlag(carContext, f.key, on)
                        if (f.key == "navOverlay" && on && !carContext.navAccess())
                            CarToast.makeText(carContext, R.string.nav_access_needed, CarToast.LENGTH_LONG).show()
                        onChanged()
                    }.setChecked(flag(carContext, f.key)).build())
            }
            list.addItem(row.build())
        }
        list.addItem(Row.Builder().setTitle(carContext.getString(R.string.gestures)).setImage(icon(R.drawable.ic_forward_10)).setBrowsable(true)
            .setOnClickListener { screenManager.push(GesturesScreen(carContext)) }.build())
        list.addItem(Row.Builder().setTitle(carContext.getString(R.string.more_on_phone)).setImage(icon(R.drawable.ic_smartphone))
            .setOnClickListener { CarToast.makeText(carContext, R.string.more_on_phone_how, CarToast.LENGTH_LONG).show() }.build())
        if (developerMode(carContext)) {
            val version = runCatching { carContext.packageManager.getPackageInfo(carContext.packageName, 0).versionName }.getOrNull().orEmpty()
            list.addItem(Row.Builder().setTitle(carContext.getString(R.string.dev_version_title)).addText(version)
                .addText("${carContext.getString(R.string.dev_package_title)}: ${carContext.packageName}").build())
        }
        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.settings))
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}

private class ChoiceScreen(ctx: CarContext, private val c: Choice, private val onPicked: () -> Unit) : Screen(ctx) {
    override fun onGetTemplate(): ListTemplate {
        val keys = c.options.keys.toList()
        val list = ItemList.Builder()
        c.options.values.forEach { list.addItem(Row.Builder().setTitle(carContext.getString(it)).build()) }
        list.setSelectedIndex(keys.indexOf(choice(carContext, c)))
        list.setOnSelectedListener { i ->
            setChoice(carContext, c, keys[i])
            onPicked()
            screenManager.pop()
        }
        return ListTemplate.Builder()
            .setTitle(carContext.getString(c.title))
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}

class HomeMenuScreen(ctx: CarContext, private val onPick: (String) -> Unit) : Screen(ctx) {
    override fun onGetTemplate(): ListTemplate {
        val list = ItemList.Builder()
        HOME_MENU.forEach { (url, title, icon) ->
            list.addItem(
                Row.Builder().setTitle(carContext.getString(title))
                    .setImage(CarIcon.Builder(IconCompat.createWithResource(carContext, icon)).build())
                    .setOnClickListener {
                        onPick(url)
                        screenManager.pop()
                    }
                    .build()
            )
        }
        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.go_to))
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}

internal val GESTURE_ROWS = listOf(
    Triple(R.string.gesture_double_tap, R.string.gesture_double_tap_text, R.drawable.ic_forward_10),
    Triple(R.string.gesture_bar, R.string.gesture_bar_text, R.drawable.ic_skip_next),
)

class GesturesScreen(ctx: CarContext) : Screen(ctx) {
    override fun onGetTemplate(): ListTemplate {
        val list = ItemList.Builder()
        for ((title, text, icon) in GESTURE_ROWS) list.addItem(
            Row.Builder().setTitle(carContext.getString(title)).addText(carContext.getString(text))
                .setImage(CarIcon.Builder(IconCompat.createWithResource(carContext, icon)).build()).build()
        )
        return ListTemplate.Builder()
            .setTitle(carContext.getString(R.string.gestures))
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}

class SignInScreen(ctx: CarContext) : Screen(ctx) {
    override fun onGetTemplate() = MessageTemplate.Builder(carContext.getString(R.string.signin_car_text))
        .setTitle(carContext.getString(R.string.signin_car_title))
        .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_smartphone)).build())
        .addAction(Action.Builder().setTitle(carContext.getString(android.R.string.ok)).setOnClickListener { screenManager.pop() }.build())
        .build()
}

class CarNoticeScreen(ctx: CarContext) : Screen(ctx) {
    override fun onGetTemplate() = MessageTemplate.Builder(carContext.getString(R.string.safety_car))
        .setTitle(carContext.getString(R.string.safety_title))
        .setIcon(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_smartphone)).build())
        .addAction(Action.Builder().setTitle(carContext.getString(R.string.safety_accept)).setOnClickListener { screenManager.pop() }.build())
        .build()
}

class SearchScreen(ctx: CarContext, private val onQuery: (String) -> Unit) : Screen(ctx) {
    private fun search(q: String) {
        val prefs = prefs(carContext)
        prefs.edit().putString("recentSearches", addRecentSearch(recentSearches(prefs), q).joinToString("\n")).apply()
        onQuery(q)
        screenManager.pop()
    }

    override fun onGetTemplate(): SearchTemplate {
        val list = ItemList.Builder().setNoItemsMessage(carContext.getString(R.string.search_hint))
        for (q in recentSearches(prefs(carContext))) list.addItem(
            Row.Builder().setTitle(q).setImage(CarIcon.Builder(IconCompat.createWithResource(carContext, R.drawable.ic_history)).build())
                .setOnClickListener { search(q) }.build()
        )
        return SearchTemplate.Builder(object : SearchTemplate.SearchCallback {
            override fun onSearchSubmitted(searchText: String) = search(searchText)
        })
            .setHeaderAction(Action.BACK)
            .setShowKeyboardByDefault(true)
            .setItemList(list.build())
            .build()
    }
}

private fun recentSearches(prefs: SharedPreferences) = prefs.getString("recentSearches", "").orEmpty().lines().filter { it.isNotBlank() }

internal fun addRecentSearch(recent: List<String>, q: String): List<String> {
    val t = q.trim()
    if (t.isEmpty()) return recent
    return (listOf(t) + recent.filterNot { it.equals(t, ignoreCase = true) }).take(5)
}
