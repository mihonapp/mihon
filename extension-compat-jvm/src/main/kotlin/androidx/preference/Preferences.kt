package androidx.preference

import android.content.Context

open class Preference(val context: Context) {
    var key: String? = null
    var title: CharSequence? = null
    var summary: CharSequence? = null
    var isEnabled: Boolean = true
    var isVisible: Boolean = true
    var isPersistent: Boolean = true
    var defaultValue: Any? = null
        private set
    var onPreferenceChangeListener: OnPreferenceChangeListener? = null
        private set

    fun setDefaultValue(defaultValue: Any?) {
        this.defaultValue = defaultValue
    }

    fun setOnPreferenceChangeListener(listener: OnPreferenceChangeListener?) {
        this.onPreferenceChangeListener = listener
    }

    fun callChangeListener(newValue: Any?): Boolean {
        return onPreferenceChangeListener?.onPreferenceChange(this, newValue) ?: true
    }

    fun interface OnPreferenceChangeListener {
        fun onPreferenceChange(preference: Preference, newValue: Any?): Boolean
    }
}

open class DialogPreference(context: Context) : Preference(context) {
    var dialogTitle: CharSequence? = null
    var dialogMessage: CharSequence? = null
    var positiveButtonText: CharSequence? = null
    var negativeButtonText: CharSequence? = null
}

open class EditTextPreference(context: Context) : DialogPreference(context) {
    var text: String? = null

    fun interface OnBindEditTextListener {
        fun onBindEditText(editText: Any)
    }

    fun setOnBindEditTextListener(listener: OnBindEditTextListener?) {
        // No-op on Desktop JVM; UI binds its own text field
    }
}

open class ListPreference(context: Context) : DialogPreference(context) {
    var entries: Array<CharSequence>? = null
    var entryValues: Array<CharSequence>? = null
    var value: String? = null

    val entry: CharSequence?
        get() {
            val index = findIndexOfValue(value)
            val currentEntries = entries ?: return null
            return if (index in currentEntries.indices) currentEntries[index] else null
        }

    fun findIndexOfValue(value: String?): Int {
        if (value == null) return -1
        return entryValues?.indexOfFirst { it.toString() == value } ?: -1
    }
}

open class MultiSelectListPreference(context: Context) : DialogPreference(context) {
    var entries: Array<CharSequence>? = null
    var entryValues: Array<CharSequence>? = null
    var values: Set<String> = emptySet()
}

open class TwoStatePreference(context: Context) : Preference(context) {
    var isChecked: Boolean = false
    var summaryOn: CharSequence? = null
    var summaryOff: CharSequence? = null
}

open class SwitchPreferenceCompat(context: Context) : TwoStatePreference(context)

open class CheckBoxPreference(context: Context) : TwoStatePreference(context)

open class PreferenceGroup(context: Context) : Preference(context) {
    private val _preferences = mutableListOf<Preference>()

    val preferences: List<Preference>
        get() = _preferences.toList()

    val preferenceCount: Int
        get() = _preferences.size

    fun addPreference(preference: Preference): Boolean {
        _preferences.add(preference)
        return true
    }

    fun removePreference(preference: Preference): Boolean {
        return _preferences.remove(preference)
    }

    fun getPreference(index: Int): Preference = _preferences[index]

    @Suppress("UNCHECKED_CAST")
    fun <T : Preference> findPreference(key: CharSequence): T? {
        val target = key.toString()
        for (pref in _preferences) {
            if (pref.key == target) return pref as? T
            if (pref is PreferenceGroup) {
                pref.findPreference<T>(target)?.let { return it }
            }
        }
        return null
    }
}

class PreferenceCategory(context: Context) : PreferenceGroup(context)

class PreferenceScreen(context: Context) : PreferenceGroup(context)
