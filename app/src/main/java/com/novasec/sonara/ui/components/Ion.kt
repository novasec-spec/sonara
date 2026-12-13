package com.novasec.sonara.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.novasec.sonara.R

/** Ionicons (MIT) bundled as vector drawables. */
object Ion {
    val play = R.drawable.ion_play
    val pause = R.drawable.ion_pause
    val next = R.drawable.ion_play_skip_forward
    val prev = R.drawable.ion_play_skip_back
    val shuffle = R.drawable.ion_shuffle
    val repeat = R.drawable.ion_repeat
    val heart = R.drawable.ion_heart
    val heartOutline = R.drawable.ion_heart_outline
    val list = R.drawable.ion_list
    val timer = R.drawable.ion_timer_outline
    val moon = R.drawable.ion_moon_outline
    val search = R.drawable.ion_search_outline
    val home = R.drawable.ion_home_outline
    val homeFilled = R.drawable.ion_home
    val library = R.drawable.ion_library_outline
    val libraryFilled = R.drawable.ion_library
    val searchFilled = R.drawable.ion_search
    val settings = R.drawable.ion_settings_outline
    val notes = R.drawable.ion_musical_notes
    val notesOutline = R.drawable.ion_musical_notes_outline
    val note = R.drawable.ion_musical_note
    val disc = R.drawable.ion_disc_outline
    val person = R.drawable.ion_person_outline
    val people = R.drawable.ion_people_outline
    val folder = R.drawable.ion_folder_outline
    val folderOpen = R.drawable.ion_folder_open_outline
    val chevronDown = R.drawable.ion_chevron_down
    val back = R.drawable.ion_chevron_back
    val forward = R.drawable.ion_chevron_forward
    val more = R.drawable.ion_ellipsis_vertical
    val moreH = R.drawable.ion_ellipsis_horizontal
    val add = R.drawable.ion_add
    val addCircle = R.drawable.ion_add_circle_outline
    val close = R.drawable.ion_close
    val trash = R.drawable.ion_trash_outline
    val drag = R.drawable.ion_reorder_three
    val up = R.drawable.ion_arrow_up
    val down = R.drawable.ion_arrow_down
    val mic = R.drawable.ion_mic_outline
    val stats = R.drawable.ion_stats_chart_outline
    val statsFilled = R.drawable.ion_stats_chart
    val time = R.drawable.ion_time_outline
    val speed = R.drawable.ion_speedometer_outline
    val info = R.drawable.ion_information_circle_outline
    val share = R.drawable.ion_share_social_outline
    val albums = R.drawable.ion_albums_outline
    val sparkles = R.drawable.ion_sparkles_outline
    val refresh = R.drawable.ion_refresh
    val check = R.drawable.ion_checkmark
    val checkCircle = R.drawable.ion_checkmark_circle
    val pencil = R.drawable.ion_pencil
    val palette = R.drawable.ion_color_palette_outline
    val sort = R.drawable.ion_swap_vertical
    val copy = R.drawable.ion_copy_outline
    val image = R.drawable.ion_image_outline
    val volume = R.drawable.ion_volume_high_outline
    val headset = R.drawable.ion_headset_outline
    val flame = R.drawable.ion_flame_outline
    val calendar = R.drawable.ion_calendar_outline
    val playCircle = R.drawable.ion_play_circle
    val playNext = R.drawable.ion_play_forward
    val radio = R.drawable.ion_radio_outline
    val layers = R.drawable.ion_layers_outline
    val shield = R.drawable.ion_shield_checkmark_outline
    val sun = R.drawable.ion_sunny_outline
    val contrast = R.drawable.ion_contrast_outline
    val eyeOff = R.drawable.ion_eye_off_outline
    val removeCircle = R.drawable.ion_remove_circle_outline
    val grid = R.drawable.ion_grid_outline
    val expand = R.drawable.ion_expand_outline
    val pulse = R.drawable.ion_pulse_outline
    val trophy = R.drawable.ion_trophy_outline
    val hourglass = R.drawable.ion_hourglass_outline
    val offline = R.drawable.ion_cloud_offline_outline
    val redo = R.drawable.ion_arrow_redo_outline
    val save = R.drawable.ion_save_outline
    val download = R.drawable.ion_download_outline
    val options = R.drawable.ion_options_outline
    val document = R.drawable.ion_document_text_outline
    val cloudDownload = R.drawable.ion_cloud_download_outline
    val globe = R.drawable.ion_globe_outline
    val compass = R.drawable.ion_compass_outline
    val compassFilled = R.drawable.ion_compass
    val openLink = R.drawable.ion_open_outline
    val apps = R.drawable.ion_apps_outline
    val alarm = R.drawable.ion_alarm_outline
    val bluetooth = R.drawable.ion_bluetooth_outline
    val flash = R.drawable.ion_flash_outline
    val phone = R.drawable.ion_phone_portrait_outline
    val stopCircle = R.drawable.ion_stop_circle_outline
    val text = R.drawable.ion_text_outline
    val crossfade = R.drawable.ion_git_compare_outline
    val balance = R.drawable.ion_swap_horizontal_outline
    val ear = R.drawable.ion_ear_outline
    val edit = R.drawable.ion_create_outline
    val gift = R.drawable.ion_gift_outline
}

@Composable
fun Ic(@DrawableRes res: Int, contentDescription: String?, modifier: Modifier = Modifier, size: Dp = 22.dp, tint: Color = LocalContentColor.current) {
    Icon(painterResource(res), contentDescription, modifier.size(size), tint = tint)
}
