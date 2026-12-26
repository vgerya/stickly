package com.stickly.app.widget

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import com.stickly.app.R
import com.stickly.core.model.ReminderColor

/** Ресурсы одного цвета метки. Светлый и тёмный варианты выбирает сама система. */
internal class NoteResources(
    @param:DrawableRes val row: Int,
    @param:DrawableRes val single: Int,
    @param:DrawableRes val check: Int,
    @param:DrawableRes val dot: Int,
    @param:ColorRes val paper: Int,
    @param:ColorRes val ink: Int,
    @param:ColorRes val accent: Int,
)

internal fun noteOf(color: ReminderColor): NoteResources = when (color) {
    ReminderColor.CORAL -> NoteResources(
        R.drawable.widget_note_coral, R.drawable.widget_single_coral, R.drawable.widget_check_coral, R.drawable.widget_dot_coral,
        R.color.note_coral, R.color.note_coral_ink, R.color.note_coral_accent,
    )
    ReminderColor.AMBER -> NoteResources(
        R.drawable.widget_note_amber, R.drawable.widget_single_amber, R.drawable.widget_check_amber, R.drawable.widget_dot_amber,
        R.color.note_amber, R.color.note_amber_ink, R.color.note_amber_accent,
    )
    ReminderColor.LIME -> NoteResources(
        R.drawable.widget_note_lime, R.drawable.widget_single_lime, R.drawable.widget_check_lime, R.drawable.widget_dot_lime,
        R.color.note_lime, R.color.note_lime_ink, R.color.note_lime_accent,
    )
    ReminderColor.MINT -> NoteResources(
        R.drawable.widget_note_mint, R.drawable.widget_single_mint, R.drawable.widget_check_mint, R.drawable.widget_dot_mint,
        R.color.note_mint, R.color.note_mint_ink, R.color.note_mint_accent,
    )
    ReminderColor.SKY -> NoteResources(
        R.drawable.widget_note_sky, R.drawable.widget_single_sky, R.drawable.widget_check_sky, R.drawable.widget_dot_sky,
        R.color.note_sky, R.color.note_sky_ink, R.color.note_sky_accent,
    )
    ReminderColor.INDIGO -> NoteResources(
        R.drawable.widget_note_indigo, R.drawable.widget_single_indigo, R.drawable.widget_check_indigo, R.drawable.widget_dot_indigo,
        R.color.note_indigo, R.color.note_indigo_ink, R.color.note_indigo_accent,
    )
    ReminderColor.VIOLET -> NoteResources(
        R.drawable.widget_note_violet, R.drawable.widget_single_violet, R.drawable.widget_check_violet, R.drawable.widget_dot_violet,
        R.color.note_violet, R.color.note_violet_ink, R.color.note_violet_accent,
    )
    ReminderColor.GRAPHITE -> NoteResources(
        R.drawable.widget_note_graphite, R.drawable.widget_single_graphite, R.drawable.widget_check_graphite, R.drawable.widget_dot_graphite,
        R.color.note_graphite, R.color.note_graphite_ink, R.color.note_graphite_accent,
    )
}
