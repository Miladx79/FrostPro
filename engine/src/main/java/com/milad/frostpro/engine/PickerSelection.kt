package com.milad.frostpro.engine

/**
 * Bulk actions of the app pickers (Freeze list, exceptions…), 1.1.0. Pure, unit-tested.
 * Every action works on what the user can **see** right now ([visible] = the current filter + search results) and never
 * touches selected apps that are hidden by the filter or the search.
 */
object PickerSelection {
    fun selectAll(selected: Set<String>, visible: Collection<String>): Set<String> = selected + visible

    fun deselectAll(selected: Set<String>, visible: Collection<String>): Set<String> = selected - visible.toSet()

    fun invert(selected: Set<String>, visible: Collection<String>): Set<String> {
        val v = visible.toSet()
        return (selected - v) + (v - selected)
    }

    /** How many of [visible] are selected (for "Select all" vs "Deselect all" state). */
    fun countIn(selected: Set<String>, visible: Collection<String>): Int = visible.count { it in selected }

    /** Selected apps that are system apps (to warn the user). */
    fun systemSelected(selected: Set<String>, isSystem: (String) -> Boolean): Int = selected.count(isSystem)
}
