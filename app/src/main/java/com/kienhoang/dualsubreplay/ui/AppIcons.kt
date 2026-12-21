/*
 * Material icon vector paths extracted from androidx.compose.material:material-icons-extended:1.7.8
 * (Copyright The Android Open Source Project, Apache License 2.0). Keeping only the 80 extended
 * icons this app uses avoids pulling ~11,000 unused Compose icon classes into debug builds and R8.
 */
@file:Suppress("ktlint:standard:property-naming")

package com.kienhoang.dualsubreplay.ui

import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

private fun appIcon(
    name: String,
    vararg paths: String,
    autoMirror: Boolean = false,
): ImageVector =
    ImageVector
        .Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
            autoMirror = autoMirror,
        ).apply {
            paths.forEach { data ->
                addPath(
                    pathData = PathParser().parsePathString(data).toNodes(),
                    fill = SolidColor(Color.Black),
                )
            }
        }.build()

internal val Icons.AutoMirrored.Filled.MenuBook: ImageVector get() = AppIconCache.autoMirroredMenuBook
internal val Icons.AutoMirrored.Filled.OpenInNew: ImageVector get() = AppIconCache.autoMirroredOpenInNew
internal val Icons.AutoMirrored.Filled.Subject: ImageVector get() = AppIconCache.autoMirroredSubject
internal val Icons.AutoMirrored.Filled.Undo: ImageVector get() = AppIconCache.autoMirroredUndo
internal val Icons.AutoMirrored.Filled.VolumeUp: ImageVector get() = AppIconCache.autoMirroredVolumeUp
internal val Icons.Filled.AddComment: ImageVector get() = AppIconCache.filledAddComment
internal val Icons.Filled.ArrowDownward: ImageVector get() = AppIconCache.filledArrowDownward
internal val Icons.Filled.ArrowUpward: ImageVector get() = AppIconCache.filledArrowUpward
internal val Icons.Filled.AutoAwesome: ImageVector get() = AppIconCache.filledAutoAwesome
internal val Icons.Filled.AutoFixHigh: ImageVector get() = AppIconCache.filledAutoFixHigh
internal val Icons.Filled.AutoStories: ImageVector get() = AppIconCache.filledAutoStories
internal val Icons.Filled.PictureInPicture: ImageVector get() = AppIconCache.filledPictureInPicture
internal val Icons.Filled.BookmarkAdd: ImageVector get() = AppIconCache.filledBookmarkAdd
internal val Icons.Filled.BookmarkAdded: ImageVector get() = AppIconCache.filledBookmarkAdded
internal val Icons.Filled.BugReport: ImageVector get() = AppIconCache.filledBugReport
internal val Icons.Filled.Celebration: ImageVector get() = AppIconCache.filledCelebration
internal val Icons.Filled.CheckBox: ImageVector get() = AppIconCache.filledCheckBox
internal val Icons.Filled.CheckBoxOutlineBlank: ImageVector get() = AppIconCache.filledCheckBoxOutlineBlank
internal val Icons.Filled.Checklist: ImageVector get() = AppIconCache.filledChecklist
internal val Icons.Filled.ClosedCaption: ImageVector get() = AppIconCache.filledClosedCaption
internal val Icons.Filled.CloudOff: ImageVector get() = AppIconCache.filledCloudOff
internal val Icons.Filled.ColorLens: ImageVector get() = AppIconCache.filledColorLens
internal val Icons.Filled.ContentCopy: ImageVector get() = AppIconCache.filledContentCopy
internal val Icons.Filled.Description: ImageVector get() = AppIconCache.filledDescription
internal val Icons.Filled.Diamond: ImageVector get() = AppIconCache.filledDiamond
internal val Icons.Filled.Download: ImageVector get() = AppIconCache.filledDownload
internal val Icons.Filled.EmojiEvents: ImageVector get() = AppIconCache.filledEmojiEvents
internal val Icons.Filled.ErrorOutline: ImageVector get() = AppIconCache.filledErrorOutline
internal val Icons.Filled.ExpandLess: ImageVector get() = AppIconCache.filledExpandLess
internal val Icons.Filled.ExpandMore: ImageVector get() = AppIconCache.filledExpandMore
internal val Icons.Filled.Extension: ImageVector get() = AppIconCache.filledExtension
internal val Icons.Filled.FastForward: ImageVector get() = AppIconCache.filledFastForward
internal val Icons.Filled.Fullscreen: ImageVector get() = AppIconCache.filledFullscreen
internal val Icons.Filled.History: ImageVector get() = AppIconCache.filledHistory
internal val Icons.Filled.Image: ImageVector get() = AppIconCache.filledImage
internal val Icons.Filled.Insights: ImageVector get() = AppIconCache.filledInsights
internal val Icons.Filled.Key: ImageVector get() = AppIconCache.filledKey
internal val Icons.Filled.Language: ImageVector get() = AppIconCache.filledLanguage
internal val Icons.Filled.Lightbulb: ImageVector get() = AppIconCache.filledLightbulb
internal val Icons.Filled.ManageAccounts: ImageVector get() = AppIconCache.filledManageAccounts
internal val Icons.Filled.MilitaryTech: ImageVector get() = AppIconCache.filledMilitaryTech
internal val Icons.Filled.MoreHoriz: ImageVector get() = AppIconCache.filledMoreHoriz
internal val Icons.Filled.MusicNote: ImageVector get() = AppIconCache.filledMusicNote
internal val Icons.Filled.OndemandVideo: ImageVector get() = AppIconCache.filledOndemandVideo
internal val Icons.Filled.Palette: ImageVector get() = AppIconCache.filledPalette
internal val Icons.Filled.PictureAsPdf: ImageVector get() = AppIconCache.filledPictureAsPdf
internal val Icons.Filled.Psychology: ImageVector get() = AppIconCache.filledPsychology
internal val Icons.Filled.Public: ImageVector get() = AppIconCache.filledPublic
internal val Icons.Filled.RecordVoiceOver: ImageVector get() = AppIconCache.filledRecordVoiceOver
internal val Icons.Filled.Remove: ImageVector get() = AppIconCache.filledRemove
internal val Icons.Filled.RepeatOne: ImageVector get() = AppIconCache.filledRepeatOne
internal val Icons.Filled.Replay: ImageVector get() = AppIconCache.filledReplay
internal val Icons.Filled.School: ImageVector get() = AppIconCache.filledSchool
internal val Icons.Filled.Science: ImageVector get() = AppIconCache.filledScience
internal val Icons.Filled.Screenshot: ImageVector get() = AppIconCache.filledScreenshot
internal val Icons.Filled.Security: ImageVector get() = AppIconCache.filledSecurity
internal val Icons.Filled.SettingsBackupRestore: ImageVector get() = AppIconCache.filledSettingsBackupRestore
internal val Icons.Filled.Shield: ImageVector get() = AppIconCache.filledShield
internal val Icons.Filled.SkipNext: ImageVector get() = AppIconCache.filledSkipNext
internal val Icons.Filled.SkipPrevious: ImageVector get() = AppIconCache.filledSkipPrevious
internal val Icons.Filled.SportsEsports: ImageVector get() = AppIconCache.filledSportsEsports
internal val Icons.Filled.Stop: ImageVector get() = AppIconCache.filledStop
internal val Icons.Filled.Style: ImageVector get() = AppIconCache.filledStyle
internal val Icons.Filled.Subtitles: ImageVector get() = AppIconCache.filledSubtitles
internal val Icons.Filled.SystemUpdate: ImageVector get() = AppIconCache.filledSystemUpdate
internal val Icons.Filled.Tab: ImageVector get() = AppIconCache.filledTab
internal val Icons.Filled.TextFields: ImageVector get() = AppIconCache.filledTextFields
internal val Icons.Filled.Translate: ImageVector get() = AppIconCache.filledTranslate
internal val Icons.Filled.TravelExplore: ImageVector get() = AppIconCache.filledTravelExplore
internal val Icons.Filled.Tune: ImageVector get() = AppIconCache.filledTune
internal val Icons.Filled.ViewDay: ImageVector get() = AppIconCache.filledViewDay
internal val Icons.Filled.Visibility: ImageVector get() = AppIconCache.filledVisibility
internal val Icons.Filled.VisibilityOff: ImageVector get() = AppIconCache.filledVisibilityOff
internal val Icons.Outlined.Flag: ImageVector get() = AppIconCache.outlinedFlag
internal val Icons.Outlined.Mail: ImageVector get() = AppIconCache.outlinedMail
internal val Icons.Outlined.DeleteForever: ImageVector get() = AppIconCache.outlinedDeleteForever
internal val Icons.Outlined.DoneAll: ImageVector get() = AppIconCache.outlinedDoneAll
internal val Icons.Outlined.Drafts: ImageVector get() = AppIconCache.outlinedDrafts
internal val Icons.Outlined.MarkEmailUnread: ImageVector get() = AppIconCache.outlinedMarkEmailUnread
internal val Icons.Outlined.RestoreFromTrash: ImageVector get() = AppIconCache.outlinedRestoreFromTrash

private object AppIconCache {
    val autoMirroredOpenInNew: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "AutoMirrored.Filled.OpenInNew",
            "M19,19 H5 V5 h7 V3 H5 c-1.11,0,-2,0.9,-2,2 v14 c0,1.1,0.89,2,2,2 h14 c1.1,0,2,-0.9,2,-2 " +
                "v-7 h-2 v7 Z M14,3 v2 h3.59 l-9.83,9.83 l1.41,1.41 L19,6.41 V10 h2 V3 h-7 Z",
            autoMirror = true,
        )
    }

    val autoMirroredSubject: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "AutoMirrored.Filled.Subject",
            "M14,17 L4,17 v2 h10 v-2 Z M20,9 L4,9 v2 h16 L20,9 Z M4,15 h16 v-2 L4,13 v2 Z M4,5 v2 h16 " +
                "L20,5 L4,5 Z",
            autoMirror = true,
        )
    }

    val autoMirroredUndo: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "AutoMirrored.Filled.Undo",
            "M12.5,8 c-2.65,0,-5.05,0.99,-6.9,2.6 L2,7 v9 h9 l-3.62,-3.62 " +
                "c1.39,-1.16,3.16,-1.88,5.12,-1.88 c3.54,0,6.55,2.31,7.6,5.5 l2.37,-0.78 " +
                "C21.08,11.03,17.15,8,12.5,8 Z",
            autoMirror = true,
        )
    }

    val autoMirroredVolumeUp: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "AutoMirrored.Filled.VolumeUp",
            "M3,9 v6 h4 l5,5 L12,4 L7,9 L3,9 Z M16.5,12 c0,-1.77,-1.02,-3.29,-2.5,-4.03 v8.05 " +
                "c1.48,-0.73,2.5,-2.25,2.5,-4.02 Z M14,3.23 v2.06 c2.89,0.86,5,3.54,5,6.71 " +
                "s-2.11,5.85,-5,6.71 v2.06 c4.01,-0.91,7,-4.49,7,-8.77 s-2.99,-7.86,-7,-8.77 Z",
            autoMirror = true,
        )
    }

    val filledAddComment: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.AddComment",
            "M21.99,4 c0,-1.1,-0.89,-2,-1.99,-2 H4 c-1.1,0,-2,0.9,-2,2 v12 c0,1.1,0.9,2,2,2 h14 l4,4 " +
                "l-0.01,-18 Z M17,11 h-4 v4 h-2 v-4 H7 V9 h4 V5 h2 v4 h4 v2 Z",
        )
    }

    val filledArrowDownward: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.ArrowDownward",
            "M20,12 l-1.41,-1.41 L13,16.17 V4 h-2 v12.17 l-5.58,-5.59 L4,12 l8,8 l8,-8 Z",
        )
    }

    val filledArrowUpward: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.ArrowUpward",
            "M4,12 l1.41,1.41 L11,7.83 V20 h2 V7.83 l5.58,5.59 L20,12 l-8,-8 l-8,8 Z",
        )
    }

    val filledAutoAwesome: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.AutoAwesome",
            "M19,9 l1.25,-2.75 L23,5 l-2.75,-1.25 L19,1 l-1.25,2.75 L15,5 l2.75,1.25 L19,9 Z M11.5,9.5 " +
                "L9,4 L6.5,9.5 L1,12 l5.5,2.5 L9,20 l2.5,-5.5 L17,12 l-5.5,-2.5 Z M19,15 l-1.25,2.75 L15,19 " +
                "l2.75,1.25 L19,23 l1.25,-2.75 L23,19 l-2.75,-1.25 L19,15 Z",
        )
    }

    val filledAutoFixHigh: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.AutoFixHigh",
            "M7.5,5.6 L10,7 L8.6,4.5 L10,2 L7.5,3.4 L5,2 l1.4,2.5 L5,7 Z M19.5,15.4 L17,14 l1.4,2.5 " +
                "L17,19 l2.5,-1.4 L22,19 l-1.4,-2.5 L22,14 Z M22,2 l-2.5,1.4 L17,2 l1.4,2.5 L17,7 l2.5,-1.4 " +
                "L22,7 l-1.4,-2.5 Z M14.37,7.29 c-0.39,-0.39,-1.02,-0.39,-1.41,0 L1.29,18.96 " +
                "c-0.39,0.39,-0.39,1.02,0,1.41 l2.34,2.34 c0.39,0.39,1.02,0.39,1.41,0 L16.7,11.05 " +
                "c0.39,-0.39,0.39,-1.02,0,-1.41 l-2.33,-2.35 Z M13.34,12.78 l-2.12,-2.12 l2.44,-2.44 " +
                "l2.12,2.12 l-2.44,2.44 Z",
        )
    }

    val filledAutoStories: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.AutoStories",
            "M19,1 l-5,5 v11 l5,-4.5 L19,1 Z M1,6 v14.65 c0,0.25,0.25,0.5,0.5,0.5 " +
                "c0.1,0,0.15,-0.05,0.25,-0.05 C3.1,20.45,5.05,20,6.5,20 c1.95,0,4.05,0.4,5.5,1.5 L12,6 " +
                "c-1.45,-1.1,-3.55,-1.5,-5.5,-1.5 S2.45,4.9,1,6 Z M23,19.5 L23,6 " +
                "c-0.6,-0.45,-1.25,-0.75,-2,-1 v13.5 c-1.1,-0.35,-2.3,-0.5,-3.5,-0.5 " +
                "c-1.7,0,-4.15,0.65,-5.5,1.5 v2 c1.35,-0.85,3.8,-1.5,5.5,-1.5 c1.65,0,3.35,0.3,4.75,1.05 " +
                "c0.1,0.05,0.15,0.05,0.25,0.05 c0.25,0,0.5,-0.25,0.5,-0.5 v-1.1 Z",
        )
    }

    val filledPictureInPicture: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.PictureInPicture",
            "M2,3 H22 V21 H2 Z M4,5 V19 H20 V5 Z",
            "M11,11 H18 V17 H11 Z",
        )
    }

    val filledBookmarkAdd: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.BookmarkAdd",
            "M21,7 h-2 v2 h-2 V7 h-2 V5 h2 V3 h2 v2 h2 V7 Z M19,21 l-7,-3 l-7,3 V5 c0,-1.1,0.9,-2,2,-2 " +
                "l7,0 c-0.63,0.84,-1,1.87,-1,3 c0,2.76,2.24,5,5,5 c0.34,0,0.68,-0.03,1,-0.1 V21 Z",
        )
    }

    val filledBookmarkAdded: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.BookmarkAdded",
            "M19,21 l-7,-3 l-7,3 V5 c0,-1.1,0.9,-2,2,-2 l7,0 c-0.63,0.84,-1,1.87,-1,3 " +
                "c0,2.76,2.24,5,5,5 c0.34,0,0.68,-0.03,1,-0.1 V21 Z M17.83,9 L15,6.17 l1.41,-1.41 " +
                "l1.41,1.41 l3.54,-3.54 l1.41,1.41 L17.83,9 Z",
        )
    }

    val filledBugReport: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.BugReport",
            "M20,8 h-2.81 c-0.45,-0.78,-1.07,-1.45,-1.82,-1.96 L17,4.41 L15.59,3 l-2.17,2.17 " +
                "C12.96,5.06,12.49,5,12,5 c-0.49,0,-0.96,0.06,-1.41,0.17 L8.41,3 L7,4.41 l1.62,1.63 " +
                "C7.88,6.55,7.26,7.22,6.81,8 L4,8 v2 h2.09 c-0.05,0.33,-0.09,0.66,-0.09,1 v1 L4,12 v2 h2 v1 " +
                "c0,0.34,0.04,0.67,0.09,1 L4,16 v2 h2.81 c1.04,1.79,2.97,3,5.19,3 s4.15,-1.21,5.19,-3 " +
                "L20,18 v-2 h-2.09 c0.05,-0.33,0.09,-0.66,0.09,-1 v-1 h2 v-2 h-2 v-1 " +
                "c0,-0.34,-0.04,-0.67,-0.09,-1 L20,10 L20,8 Z M14,16 h-4 v-2 h4 v2 Z M14,12 h-4 v-2 h4 v2 Z",
        )
    }

    val filledCelebration: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Celebration",
            "M2,22 l14,-5 l-9,-9 Z",
            "M14.53,12.53 l5.59,-5.59 c0.49,-0.49,1.28,-0.49,1.77,0 l0.59,0.59 l1.06,-1.06 l-0.59,-0.59 " +
                "c-1.07,-1.07,-2.82,-1.07,-3.89,0 l-5.59,5.59 L14.53,12.53 Z",
            "M10.06,6.88 L9.47,7.47 l1.06,1.06 l0.59,-0.59 c1.07,-1.07,1.07,-2.82,0,-3.89 l-0.59,-0.59 " +
                "L9.47,4.53 l0.59,0.59 C10.54,5.6,10.54,6.4,10.06,6.88 Z",
            "M17.06,11.88 l-1.59,1.59 l1.06,1.06 l1.59,-1.59 c0.49,-0.49,1.28,-0.49,1.77,0 l1.61,1.61 " +
                "l1.06,-1.06 l-1.61,-1.61 C19.87,10.81,18.13,10.81,17.06,11.88 Z",
            "M15.06,5.88 l-3.59,3.59 l1.06,1.06 l3.59,-3.59 c1.07,-1.07,1.07,-2.82,0,-3.89 l-1.59,-1.59 " +
                "l-1.06,1.06 l1.59,1.59 C15.54,4.6,15.54,5.4,15.06,5.88 Z",
        )
    }

    val filledCheckBox: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.CheckBox",
            "M19,3 L5,3 c-1.11,0,-2,0.9,-2,2 v14 c0,1.1,0.89,2,2,2 h14 c1.11,0,2,-0.9,2,-2 L21,5 " +
                "c0,-1.1,-0.89,-2,-2,-2 Z M10,17 l-5,-5 l1.41,-1.41 L10,14.17 l7.59,-7.59 L19,8 l-9,9 Z",
        )
    }

    val filledCheckBoxOutlineBlank: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.CheckBoxOutlineBlank",
            "M19,5 v14 H5 V5 h14 m0,-2 H5 c-1.1,0,-2,0.9,-2,2 v14 c0,1.1,0.9,2,2,2 h14 " +
                "c1.1,0,2,-0.9,2,-2 V5 c0,-1.1,-0.9,-2,-2,-2 Z",
        )
    }

    val filledChecklist: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Checklist",
            "M22,7 h-9 v2 h9 V7 Z M22,15 h-9 v2 h9 V15 Z M5.54,11 L2,7.46 l1.41,-1.41 l2.12,2.12 " +
                "l4.24,-4.24 l1.41,1.41 L5.54,11 Z M5.54,19 L2,15.46 l1.41,-1.41 l2.12,2.12 l4.24,-4.24 " +
                "l1.41,1.41 L5.54,19 Z",
        )
    }

    val filledClosedCaption: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.ClosedCaption",
            "M19,4 L5,4 c-1.11,0,-2,0.9,-2,2 v12 c0,1.1,0.89,2,2,2 h14 c1.1,0,2,-0.9,2,-2 L21,6 " +
                "c0,-1.1,-0.9,-2,-2,-2 Z M11,11 L9.5,11 v-0.5 h-2 v3 h2 L9.5,13 L11,13 v1 " +
                "c0,0.55,-0.45,1,-1,1 L7,15 c-0.55,0,-1,-0.45,-1,-1 v-4 c0,-0.55,0.45,-1,1,-1 h3 " +
                "c0.55,0,1,0.45,1,1 v1 Z M18,11 h-1.5 v-0.5 h-2 v3 h2 L16.5,13 L18,13 v1 " +
                "c0,0.55,-0.45,1,-1,1 h-3 c-0.55,0,-1,-0.45,-1,-1 v-4 c0,-0.55,0.45,-1,1,-1 h3 " +
                "c0.55,0,1,0.45,1,1 v1 Z",
        )
    }

    val filledCloudOff: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.CloudOff",
            "M19.35,10.04 C18.67,6.59,15.64,4,12,4 c-1.48,0,-2.85,0.43,-4.01,1.17 l1.46,1.46 " +
                "C10.21,6.23,11.08,6,12,6 c3.04,0,5.5,2.46,5.5,5.5 v0.5 H19 c1.66,0,3,1.34,3,3 " +
                "c0,1.13,-0.64,2.11,-1.56,2.62 l1.45,1.45 C23.16,18.16,24,16.68,24,15 " +
                "c0,-2.64,-2.05,-4.78,-4.65,-4.96 Z M3,5.27 l2.75,2.74 C2.56,8.15,0,10.77,0,14 " +
                "c0,3.31,2.69,6,6,6 h11.73 l2,2 L21,20.73 L4.27,4 L3,5.27 Z M7.73,10 l8,8 H6 " +
                "c-2.21,0,-4,-1.79,-4,-4 s1.79,-4,4,-4 h1.73 Z",
        )
    }

    val filledColorLens: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.ColorLens",
            "M12,3 c-4.97,0,-9,4.03,-9,9 s4.03,9,9,9 c0.83,0,1.5,-0.67,1.5,-1.5 " +
                "c0,-0.39,-0.15,-0.74,-0.39,-1.01 c-0.23,-0.26,-0.38,-0.61,-0.38,-0.99 " +
                "c0,-0.83,0.67,-1.5,1.5,-1.5 L16,16 c2.76,0,5,-2.24,5,-5 c0,-4.42,-4.03,-8,-9,-8 Z M6.5,12 " +
                "c-0.83,0,-1.5,-0.67,-1.5,-1.5 S5.67,9,6.5,9 S8,9.67,8,10.5 S7.33,12,6.5,12 Z M9.5,8 " +
                "C8.67,8,8,7.33,8,6.5 S8.67,5,9.5,5 s1.5,0.67,1.5,1.5 S10.33,8,9.5,8 Z M14.5,8 " +
                "c-0.83,0,-1.5,-0.67,-1.5,-1.5 S13.67,5,14.5,5 s1.5,0.67,1.5,1.5 S15.33,8,14.5,8 Z M17.5,12 " +
                "c-0.83,0,-1.5,-0.67,-1.5,-1.5 S16.67,9,17.5,9 s1.5,0.67,1.5,1.5 s-0.67,1.5,-1.5,1.5 Z",
        )
    }

    val filledContentCopy: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.ContentCopy",
            "M16,1 L4,1 c-1.1,0,-2,0.9,-2,2 v14 h2 L4,3 h12 L16,1 Z M19,5 L8,5 c-1.1,0,-2,0.9,-2,2 v14 " +
                "c0,1.1,0.9,2,2,2 h11 c1.1,0,2,-0.9,2,-2 L21,7 c0,-1.1,-0.9,-2,-2,-2 Z M19,21 L8,21 L8,7 " +
                "h11 v14 Z",
        )
    }

    val filledDescription: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Description",
            "M14,2 L6,2 c-1.1,0,-1.99,0.9,-1.99,2 L4,20 c0,1.1,0.89,2,1.99,2 L18,22 c1.1,0,2,-0.9,2,-2 " +
                "L20,8 l-6,-6 Z M16,18 L8,18 v-2 h8 v2 Z M16,14 L8,14 v-2 h8 v2 Z M13,9 L13,3.5 L18.5,9 " +
                "L13,9 Z",
        )
    }

    val filledDiamond: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Diamond",
            "M12.16,3 l-0.32,0 l-2.63,5.25 l5.58,0 Z",
            "M16.46,8.25 l5.16,0 l-2.62,-5.25 l-5.16,0 Z",
            "M21.38,9.75 l-8.63,0 l0,10.35 Z",
            "M11.25,20.1 l0,-10.35 l-8.63,0 Z",
            "M7.54,8.25 l2.62,-5.25 l-5.16,0 l-2.62,5.25 Z",
        )
    }

    val filledDownload: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Download",
            "M5,20 h14 v-2 H5 V20 Z M19,9 h-4 V3 H9 v6 H5 l7,7 L19,9 Z",
        )
    }

    val filledEmojiEvents: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.EmojiEvents",
            "M19,5 h-2 V3 H7 v2 H5 C3.9,5,3,5.9,3,7 v1 c0,2.55,1.92,4.63,4.39,4.94 " +
                "c0.63,1.5,1.98,2.63,3.61,2.96 V19 H7 v2 h10 v-2 h-4 v-3.1 " +
                "c1.63,-0.33,2.98,-1.46,3.61,-2.96 C19.08,12.63,21,10.55,21,8 V7 C21,5.9,20.1,5,19,5 Z M5,8 " +
                "V7 h2 v3.82 C5.84,10.4,5,9.3,5,8 Z M19,8 c0,1.3,-0.84,2.4,-2,2.82 V7 h2 V8 Z",
        )
    }

    val filledErrorOutline: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.ErrorOutline",
            "M11,15 h2 v2 h-2 Z M11,7 h2 v6 h-2 Z M11.99,2 C6.47,2,2,6.48,2,12 s4.47,10,9.99,10 " +
                "C17.52,22,22,17.52,22,12 S17.52,2,11.99,2 Z M12,20 c-4.42,0,-8,-3.58,-8,-8 s3.58,-8,8,-8 " +
                "s8,3.58,8,8 s-3.58,8,-8,8 Z",
        )
    }

    val filledExpandLess: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.ExpandLess",
            "M12,8 l-6,6 l1.41,1.41 L12,10.83 l4.59,4.58 L18,14 Z",
        )
    }

    val filledExpandMore: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.ExpandMore",
            "M16.59,8.59 L12,13.17 L7.41,8.59 L6,10 l6,6 l6,-6 Z",
        )
    }

    val filledFastForward: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.FastForward",
            "M4,18 l8.5,-6 L4,6 v12 Z M13,6 v12 l8.5,-6 L13,6 Z",
        )
    }

    val filledFullscreen: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Fullscreen",
            "M7,14 L5,14 v5 h5 v-2 L7,17 v-3 Z M5,10 h2 L7,7 h3 L10,5 L5,5 v5 Z M17,17 h-3 v2 h5 v-5 " +
                "h-2 v3 Z M14,5 v2 h3 v3 h2 L19,5 h-5 Z",
        )
    }

    val filledHistory: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.History",
            "M13,3 c-4.97,0,-9,4.03,-9,9 L1,12 l3.89,3.89 l0.07,0.14 L9,12 L6,12 c0,-3.87,3.13,-7,7,-7 " +
                "s7,3.13,7,7 s-3.13,7,-7,7 c-1.93,0,-3.68,-0.79,-4.94,-2.06 l-1.42,1.42 " +
                "C8.27,19.99,10.51,21,13,21 c4.97,0,9,-4.03,9,-9 s-4.03,-9,-9,-9 Z M12,8 v5 l4.28,2.54 " +
                "l0.72,-1.21 l-3.5,-2.08 L13.5,8 L12,8 Z",
        )
    }

    val filledImage: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Image",
            "M21,19 V5 c0,-1.1,-0.9,-2,-2,-2 H5 c-1.1,0,-2,0.9,-2,2 v14 c0,1.1,0.9,2,2,2 h14 " +
                "c1.1,0,2,-0.9,2,-2 Z M8.5,13.5 l2.5,3.01 L14.5,12 l4.5,6 H5 l3.5,-4.5 Z",
        )
    }

    val filledInsights: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Insights",
            "M21,8 c-1.45,0,-2.26,1.44,-1.93,2.51 l-3.55,3.56 c-0.3,-0.09,-0.74,-0.09,-1.04,0 " +
                "l-2.55,-2.55 C12.27,10.45,11.46,9,10,9 c-1.45,0,-2.27,1.44,-1.93,2.52 l-4.56,4.55 " +
                "C2.44,15.74,1,16.55,1,18 c0,1.1,0.9,2,2,2 c1.45,0,2.26,-1.44,1.93,-2.51 l4.55,-4.56 " +
                "c0.3,0.09,0.74,0.09,1.04,0 l2.55,2.55 C12.73,16.55,13.54,18,15,18 " +
                "c1.45,0,2.27,-1.44,1.93,-2.52 l3.56,-3.55 C21.56,12.26,23,11.45,23,10 C23,8.9,22.1,8,21,8 " +
                "Z",
            "M15,9 l0.94,-2.07 l2.06,-0.93 l-2.06,-0.93 l-0.94,-2.07 l-0.92,2.07 l-2.08,0.93 l2.08,0.93 Z",
            "M3.5,11 l0.5,-2 l2,-0.5 l-2,-0.5 l-0.5,-2 l-0.5,2 l-2,0.5 l2,0.5 Z",
        )
    }

    val filledKey: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Key",
            "M21,10 h-8.35 C11.83,7.67,9.61,6,7,6 c-3.31,0,-6,2.69,-6,6 s2.69,6,6,6 " +
                "c2.61,0,4.83,-1.67,5.65,-4 H13 l2,2 l2,-2 l2,2 l4,-4.04 L21,10 Z M7,15 " +
                "c-1.65,0,-3,-1.35,-3,-3 c0,-1.65,1.35,-3,3,-3 s3,1.35,3,3 C10,13.65,8.65,15,7,15 Z",
        )
    }

    val filledLightbulb: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Lightbulb",
            "M9,21 c0,0.55,0.45,1,1,1 h4 c0.55,0,1,-0.45,1,-1 v-1 H9 v1 Z M12,2 C8.14,2,5,5.14,5,9 " +
                "c0,2.38,1.19,4.47,3,5.74 V17 c0,0.55,0.45,1,1,1 h6 c0.55,0,1,-0.45,1,-1 v-2.26 " +
                "c1.81,-1.27,3,-3.36,3,-5.74 c0,-3.86,-3.14,-7,-7,-7 Z",
        )
    }

    val filledLanguage: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Language",
            "M11.99,2 C6.47,2,2,6.48,2,12 s4.47,10,9.99,10 C17.52,22,22,17.52,22,12 S17.52,2,11.99,2 Z " +
                "M18.92,8 h-2.95 c-0.32,-1.25,-0.78,-2.45,-1.38,-3.56 c1.84,0.63,3.37,1.91,4.33,3.56 Z " +
                "M12,4.04 c0.83,1.2,1.48,2.53,1.91,3.96 h-3.82 c0.43,-1.43,1.08,-2.76,1.91,-3.96 Z M4.26,14 " +
                "C4.1,13.36,4,12.69,4,12 s0.1,-1.36,0.26,-2 h3.38 c-0.08,0.66,-0.14,1.32,-0.14,2 " +
                "c0,0.68,0.06,1.34,0.14,2 L4.26,14 Z M5.08,16 h2.95 c0.32,1.25,0.78,2.45,1.38,3.56 " +
                "c-1.84,-0.63,-3.37,-1.9,-4.33,-3.56 Z M8.03,8 L5.08,8 c0.96,-1.66,2.49,-2.93,4.33,-3.56 " +
                "C8.81,5.55,8.35,6.75,8.03,8 Z M12,19.96 c-0.83,-1.2,-1.48,-2.53,-1.91,-3.96 h3.82 " +
                "c-0.43,1.43,-1.08,2.76,-1.91,3.96 Z M14.34,14 L9.66,14 c-0.09,-0.66,-0.16,-1.32,-0.16,-2 " +
                "c0,-0.68,0.07,-1.35,0.16,-2 h4.68 c0.09,0.65,0.16,1.32,0.16,2 c0,0.68,-0.07,1.34,-0.16,2 Z " +
                "M14.59,19.56 c0.6,-1.11,1.06,-2.31,1.38,-3.56 h2.95 c-0.96,1.65,-2.49,2.93,-4.33,3.56 Z " +
                "M16.36,14 c0.08,-0.66,0.14,-1.32,0.14,-2 c0,-0.68,-0.06,-1.34,-0.14,-2 h3.38 " +
                "c0.16,0.64,0.26,1.31,0.26,2 s-0.1,1.36,-0.26,2 h-3.38 Z",
        )
    }

    val filledManageAccounts: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.ManageAccounts",
            "M10,8 m-4,0 a4,4,0,1,1,8,0 a4,4,0,1,1,-8,0",
            "M10.67,13.02 C10.45,13.01,10.23,13,10,13 c-2.42,0,-4.68,0.67,-6.61,1.82 " +
                "C2.51,15.34,2,16.32,2,17.35 V20 h9.26 C10.47,18.87,10,17.49,10,16 " +
                "C10,14.93,10.25,13.93,10.67,13.02 Z",
            "M20.75,16 c0,-0.22,-0.03,-0.42,-0.06,-0.63 l1.14,-1.01 l-1,-1.73 l-1.45,0.49 " +
                "c-0.32,-0.27,-0.68,-0.48,-1.08,-0.63 L18,11 h-2 l-0.3,1.49 " +
                "c-0.4,0.15,-0.76,0.36,-1.08,0.63 l-1.45,-0.49 l-1,1.73 l1.14,1.01 " +
                "c-0.03,0.21,-0.06,0.41,-0.06,0.63 s0.03,0.42,0.06,0.63 l-1.14,1.01 l1,1.73 l1.45,-0.49 " +
                "c0.32,0.27,0.68,0.48,1.08,0.63 L16,21 h2 l0.3,-1.49 c0.4,-0.15,0.76,-0.36,1.08,-0.63 " +
                "l1.45,0.49 l1,-1.73 l-1.14,-1.01 C20.72,16.42,20.75,16.22,20.75,16 Z M17,18 " +
                "c-1.1,0,-2,-0.9,-2,-2 s0.9,-2,2,-2 s2,0.9,2,2 S18.1,18,17,18 Z",
        )
    }

    val filledMilitaryTech: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.MilitaryTech",
            "M17,10.43 V2 H7 v8.43 c0,0.35,0.18,0.68,0.49,0.86 l4.18,2.51 l-0.99,2.34 l-3.41,0.29 " +
                "l2.59,2.24 L9.07,22 L12,20.23 L14.93,22 l-0.78,-3.33 l2.59,-2.24 l-3.41,-0.29 l-0.99,-2.34 " +
                "l4.18,-2.51 C16.82,11.11,17,10.79,17,10.43 Z M13,12.23 l-1,0.6 l-1,-0.6 V3 h2 V12.23 Z",
        )
    }

    val filledMusicNote: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.MusicNote",
            "M12,3 v10.55 c-0.59,-0.34,-1.27,-0.55,-2,-0.55 c-2.21,0,-4,1.79,-4,4 s1.79,4,4,4 s4,-1.79,4,-4 V7 h4 V3 h-6 Z",
        )
    }

    val filledMoreHoriz: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.MoreHoriz",
            "M6,10 c-1.1,0,-2,0.9,-2,2 s0.9,2,2,2 s2,-0.9,2,-2 s-0.9,-2,-2,-2 Z M18,10 " +
                "c-1.1,0,-2,0.9,-2,2 s0.9,2,2,2 s2,-0.9,2,-2 s-0.9,-2,-2,-2 Z M12,10 c-1.1,0,-2,0.9,-2,2 " +
                "s0.9,2,2,2 s2,-0.9,2,-2 s-0.9,-2,-2,-2 Z",
        )
    }

    val filledOndemandVideo: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.OndemandVideo",
            "M21,3 L3,3 c-1.11,0,-2,0.89,-2,2 v12 c0,1.1,0.89,2,2,2 h5 v2 h8 v-2 h5 " +
                "c1.1,0,1.99,-0.9,1.99,-2 L23,5 c0,-1.11,-0.9,-2,-2,-2 Z M21,17 L3,17 L3,5 h18 v12 Z M16,11 " +
                "l-7,4 L9,7 Z",
        )
    }

    val filledPalette: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Palette",
            "M12,2 C6.49,2,2,6.49,2,12 s4.49,10,10,10 c1.38,0,2.5,-1.12,2.5,-2.5 " +
                "c0,-0.61,-0.23,-1.2,-0.64,-1.67 c-0.08,-0.1,-0.13,-0.21,-0.13,-0.33 " +
                "c0,-0.28,0.22,-0.5,0.5,-0.5 H16 c3.31,0,6,-2.69,6,-6 C22,6.04,17.51,2,12,2 Z M17.5,13 " +
                "c-0.83,0,-1.5,-0.67,-1.5,-1.5 c0,-0.83,0.67,-1.5,1.5,-1.5 s1.5,0.67,1.5,1.5 " +
                "C19,12.33,18.33,13,17.5,13 Z M14.5,9 C13.67,9,13,8.33,13,7.5 C13,6.67,13.67,6,14.5,6 " +
                "S16,6.67,16,7.5 C16,8.33,15.33,9,14.5,9 Z M5,11.5 C5,10.67,5.67,10,6.5,10 S8,10.67,8,11.5 " +
                "C8,12.33,7.33,13,6.5,13 S5,12.33,5,11.5 Z M11,7.5 C11,8.33,10.33,9,9.5,9 S8,8.33,8,7.5 " +
                "C8,6.67,8.67,6,9.5,6 S11,6.67,11,7.5 Z",
        )
    }

    val filledPictureAsPdf: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.PictureAsPdf",
            "M20,2 L8,2 c-1.1,0,-2,0.9,-2,2 v12 c0,1.1,0.9,2,2,2 h12 c1.1,0,2,-0.9,2,-2 L22,4 " +
                "c0,-1.1,-0.9,-2,-2,-2 Z M11.5,9.5 c0,0.83,-0.67,1.5,-1.5,1.5 L9,11 v2 L7.5,13 L7.5,7 L10,7 " +
                "c0.83,0,1.5,0.67,1.5,1.5 v1 Z M16.5,11.5 c0,0.83,-0.67,1.5,-1.5,1.5 h-2.5 L12.5,7 L15,7 " +
                "c0.83,0,1.5,0.67,1.5,1.5 v3 Z M20.5,8.5 L19,8.5 v1 h1.5 L20.5,11 L19,11 v2 h-1.5 L17.5,7 " +
                "h3 v1.5 Z M9,9.5 h1 v-1 L9,8.5 v1 Z M4,6 L2,6 v14 c0,1.1,0.9,2,2,2 h14 v-2 L4,20 L4,6 Z " +
                "M14,11.5 h1 v-3 h-1 v3 Z",
        )
    }

    val filledPsychology: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Psychology",
            "M13,8.57 c-0.79,0,-1.43,0.64,-1.43,1.43 s0.64,1.43,1.43,1.43 s1.43,-0.64,1.43,-1.43 " +
                "S13.79,8.57,13,8.57 Z",
            "M13,3 C9.25,3,6.2,5.94,6.02,9.64 L4.1,12.2 C3.85,12.53,4.09,13,4.5,13 H6 v3 " +
                "c0,1.1,0.9,2,2,2 h1 v3 h7 v-4.68 c2.36,-1.12,4,-3.53,4,-6.32 C20,6.13,16.87,3,13,3 Z " +
                "M16,10 c0,0.13,-0.01,0.26,-0.02,0.39 l0.83,0.66 c0.08,0.06,0.1,0.16,0.05,0.25 l-0.8,1.39 " +
                "c-0.05,0.09,-0.16,0.12,-0.24,0.09 l-0.99,-0.4 c-0.21,0.16,-0.43,0.29,-0.67,0.39 L14,13.83 " +
                "c-0.01,0.1,-0.1,0.17,-0.2,0.17 h-1.6 c-0.1,0,-0.18,-0.07,-0.2,-0.17 l-0.15,-1.06 " +
                "c-0.25,-0.1,-0.47,-0.23,-0.68,-0.39 l-0.99,0.4 c-0.09,0.03,-0.2,0,-0.25,-0.09 l-0.8,-1.39 " +
                "c-0.05,-0.08,-0.03,-0.19,0.05,-0.25 l0.84,-0.66 C10.01,10.26,10,10.13,10,10 " +
                "c0,-0.13,0.02,-0.27,0.04,-0.39 L9.19,8.95 c-0.08,-0.06,-0.1,-0.16,-0.05,-0.26 l0.8,-1.38 " +
                "c0.05,-0.09,0.15,-0.12,0.24,-0.09 l1,0.4 c0.2,-0.15,0.43,-0.29,0.67,-0.39 l0.15,-1.06 " +
                "C12.02,6.07,12.1,6,12.2,6 h1.6 c0.1,0,0.18,0.07,0.2,0.17 l0.15,1.06 " +
                "c0.24,0.1,0.46,0.23,0.67,0.39 l1,-0.4 c0.09,-0.03,0.2,0,0.24,0.09 l0.8,1.38 " +
                "c0.05,0.09,0.03,0.2,-0.05,0.26 l-0.85,0.66 C15.99,9.73,16,9.86,16,10 Z",
        )
    }

    val filledExtension: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Extension",
            "M20.5,11 H19 V7 c0,-1.1,-0.9,-2,-2,-2 h-4 V3.5 C13,2.12,11.88,1,10.5,1 S8,2.12,8,3.5 V5 H4 " +
                "c-1.1,0,-1.99,0.9,-1.99,2 v3.8 H3.5 c1.49,0,2.7,1.21,2.7,2.7 s-1.21,2.7,-2.7,2.7 H2 V20 " +
                "c0,1.1,0.9,2,2,2 h3.8 v-1.5 c0,-1.49,1.21,-2.7,2.7,-2.7 c1.49,0,2.7,1.21,2.7,2.7 V22 H17 " +
                "c1.1,0,2,-0.9,2,-2 v-4 h1.5 c1.38,0,2.5,-1.12,2.5,-2.5 S21.88,11,20.5,11 Z",
        )
    }

    val filledPublic: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Public",
            "M12,2 C6.48,2,2,6.48,2,12 s4.48,10,10,10 s10,-4.48,10,-10 S17.52,2,12,2 Z M11,19.93 " +
                "c-3.95,-0.49,-7,-3.85,-7,-7.93 c0,-0.62,0.08,-1.21,0.21,-1.79 L9,15 v1 c0,1.1,0.9,2,2,2 " +
                "v1.93 Z M17.9,17.39 c-0.26,-0.81,-1,-1.39,-1.9,-1.39 h-1 v-3 c0,-0.55,-0.45,-1,-1,-1 L8,12 " +
                "v-2 h2 c0.55,0,1,-0.45,1,-1 L11,7 h2 c1.1,0,2,-0.9,2,-2 v-0.41 c2.93,1.19,5,4.06,5,7.41 " +
                "c0,2.08,-0.8,3.97,-2.1,5.39 Z",
        )
    }

    val filledRecordVoiceOver: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.RecordVoiceOver",
            "M9,9 m-4,0 a4,4,0,1,1,8,0 a4,4,0,1,1,-8,0",
            "M9,15 c-2.67,0,-8,1.34,-8,4 v2 h16 v-2 c0,-2.66,-5.33,-4,-8,-4 Z M16.76,5.36 l-1.68,1.69 " +
                "c0.84,1.18,0.84,2.71,0,3.89 l1.68,1.69 c2.02,-2.02,2.02,-5.07,0,-7.27 Z M20.07,2 " +
                "l-1.63,1.63 c2.77,3.02,2.77,7.56,0,10.74 L20.07,16 c3.9,-3.89,3.91,-9.95,0,-14 Z",
        )
    }

    val filledRemove: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Remove",
            "M19,13 H5 v-2 h14 v2 Z",
        )
    }

    val filledRepeatOne: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.RepeatOne",
            "M7,7 h10 v3 l4,-4 l-4,-4 v3 L5,5 v6 h2 L7,7 Z M17,17 L7,17 v-3 l-4,4 l4,4 v-3 h12 v-6 h-2 " +
                "v4 Z M13,15 L13,9 h-1 l-2,1 v1 h1.5 v4 L13,15 Z",
        )
    }

    val filledReplay: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Replay",
            "M12,5 V1 L7,6 l5,5 V7 c3.31,0,6,2.69,6,6 s-2.69,6,-6,6 s-6,-2.69,-6,-6 H4 " +
                "c0,4.42,3.58,8,8,8 s8,-3.58,8,-8 s-3.58,-8,-8,-8 Z",
        )
    }

    val filledSchool: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.School",
            "M5,13.18 v4 L12,21 l7,-3.82 v-4 L12,17 l-7,-3.82 Z M12,3 L1,9 l11,6 l9,-4.91 V17 h2 V9 " +
                "L12,3 Z",
        )
    }

    val filledScience: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Science",
            "M19.8,18.4 L14,10.67 V6.5 l1.35,-1.69 C15.61,4.48,15.38,4,14.96,4 H9.04 " +
                "C8.62,4,8.39,4.48,8.65,4.81 L10,6.5 v4.17 L4.2,18.4 C3.71,19.06,4.18,20,5,20 h14 " +
                "C19.82,20,20.29,19.06,19.8,18.4 Z",
        )
    }

    val filledScreenshot: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Screenshot",
            "M17,1.01 L7,1 C5.9,1,5,1.9,5,3 v18 c0,1.1,0.9,2,2,2 h10 c1.1,0,2,-0.9,2,-2 V3 " +
                "C19,1.9,18.1,1.01,17,1.01 Z M17,18 H7 V6 h10 V18 Z M9.5,8.5 H12 V7 H8 v4 h1.5 V8.5 Z " +
                "M12,17 h4 v-4 h-1.5 v2.5 H12 V17 Z",
        )
    }

    val filledSecurity: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Security",
            "M12,1 L3,5 v6 c0,5.55,3.84,10.74,9,12 c5.16,-1.26,9,-6.45,9,-12 L21,5 l-9,-4 Z M12,11.99 " +
                "h7 c-0.53,4.12,-3.28,7.79,-7,8.94 L12,12 L5,12 L5,6.3 l7,-3.11 v8.8 Z",
        )
    }

    val filledSettingsBackupRestore: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.SettingsBackupRestore",
            "M14,12 c0,-1.1,-0.9,-2,-2,-2 s-2,0.9,-2,2 s0.9,2,2,2 s2,-0.9,2,-2 Z M12,3 " +
                "c-4.97,0,-9,4.03,-9,9 L0,12 l4,4 l4,-4 L5,12 c0,-3.87,3.13,-7,7,-7 s7,3.13,7,7 " +
                "s-3.13,7,-7,7 c-1.51,0,-2.91,-0.49,-4.06,-1.3 l-1.42,1.44 C8.04,20.3,9.94,21,12,21 " +
                "c4.97,0,9,-4.03,9,-9 s-4.03,-9,-9,-9 Z",
        )
    }

    val filledShield: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Shield",
            "M12,1 L3,5 v6 c0,5.55,3.84,10.74,9,12 c5.16,-1.26,9,-6.45,9,-12 V5 l-9,-4 Z",
        )
    }

    val filledSkipNext: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.SkipNext",
            "M6,18 l8.5,-6 L6,6 v12 Z M16,6 v12 h2 V6 h-2 Z",
        )
    }

    val filledSkipPrevious: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.SkipPrevious",
            "M6,6 h2 v12 L6,18 Z M9.5,12 l8.5,6 L18,6 Z",
        )
    }

    val filledStop: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Stop",
            "M6,6 h12 v12 H6 Z",
        )
    }

    val filledStyle: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Style",
            "M2.53,19.65 l1.34,0.56 v-9.03 l-2.43,5.86 c-0.41,1.02,0.08,2.19,1.09,2.61 Z M22.03,15.95 " +
                "L17.07,3.98 c-0.31,-0.75,-1.04,-1.21,-1.81,-1.23 c-0.26,0,-0.53,0.04,-0.79,0.15 L7.1,5.95 " +
                "c-0.75,0.31,-1.21,1.03,-1.23,1.8 c-0.01,0.27,0.04,0.54,0.15,0.8 l4.96,11.97 " +
                "c0.31,0.76,1.05,1.22,1.83,1.23 c0.26,0,0.52,-0.05,0.77,-0.15 l7.36,-3.05 " +
                "c1.02,-0.42,1.51,-1.59,1.09,-2.6 Z M7.88,8.75 c-0.55,0,-1,-0.45,-1,-1 s0.45,-1,1,-1 " +
                "s1,0.45,1,1 s-0.45,1,-1,1 Z M5.88,19.75 c0,1.1,0.9,2,2,2 h1.45 l-3.45,-8.34 v6.34 Z",
        )
    }

    val filledSubtitles: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Subtitles",
            "M20,4 L4,4 c-1.1,0,-2,0.9,-2,2 v12 c0,1.1,0.9,2,2,2 h16 c1.1,0,2,-0.9,2,-2 L22,6 " +
                "c0,-1.1,-0.9,-2,-2,-2 Z M4,12 h4 v2 L4,14 v-2 Z M14,18 L4,18 v-2 h10 v2 Z M20,18 h-4 v-2 " +
                "h4 v2 Z M20,14 L10,14 v-2 h10 v2 Z",
        )
    }

    val filledSystemUpdate: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.SystemUpdate",
            "M17,1.01 L7,1 c-1.1,0,-2,0.9,-2,2 v18 c0,1.1,0.9,2,2,2 h10 c1.1,0,2,-0.9,2,-2 L19,3 " +
                "c0,-1.1,-0.9,-1.99,-2,-1.99 Z M17,19 L7,19 L7,5 h10 v14 Z M16,13 h-3 L13,8 h-2 v5 L8,13 " +
                "l4,4 l4,-4 Z",
        )
    }

    val filledTab: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Tab",
            "M21,3 L3,3 c-1.1,0,-2,0.9,-2,2 v14 c0,1.1,0.9,2,2,2 h18 c1.1,0,2,-0.9,2,-2 L23,5 " +
                "c0,-1.1,-0.9,-2,-2,-2 Z M21,19 L3,19 L3,5 h10 v4 h8 v10 Z",
        )
    }

    val filledTextFields: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.TextFields",
            "M2.5,4 v3 h5 v12 h3 V7 h5 V4 H2.5 Z M21.5,9 h-9 v3 h3 v7 h3 v-7 h3 V9 Z",
        )
    }

    val filledTranslate: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Translate",
            "M12.87,15.07 l-2.54,-2.51 l0.03,-0.03 c1.74,-1.94,2.98,-4.17,3.71,-6.53 L17,6 L17,4 h-7 " +
                "L10,2 L8,2 v2 L1,4 v1.99 h11.17 C11.5,7.92,10.44,9.75,9,11.35 C8.07,10.32,7.3,9.19,6.69,8 " +
                "h-2 c0.73,1.63,1.73,3.17,2.98,4.56 l-5.09,5.02 L4,19 l5,-5 l3.11,3.11 l0.76,-2.04 Z " +
                "M18.5,10 h-2 L12,22 h2 l1.12,-3 h4.75 L21,22 h2 l-4.5,-12 Z M15.88,17 l1.62,-4.33 " +
                "L19.12,17 h-3.24 Z",
        )
    }

    val filledTravelExplore: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.TravelExplore",
            "M19.3,16.9 c0.4,-0.7,0.7,-1.5,0.7,-2.4 c0,-2.5,-2,-4.5,-4.5,-4.5 S11,12,11,14.5 " +
                "s2,4.5,4.5,4.5 c0.9,0,1.7,-0.3,2.4,-0.7 l3.2,3.2 l1.4,-1.4 L19.3,16.9 Z M15.5,17 " +
                "c-1.4,0,-2.5,-1.1,-2.5,-2.5 s1.1,-2.5,2.5,-2.5 s2.5,1.1,2.5,2.5 S16.9,17,15.5,17 Z M12,20 " +
                "v2 C6.48,22,2,17.52,2,12 C2,6.48,6.48,2,12,2 c4.84,0,8.87,3.44,9.8,8 h-2.07 " +
                "c-0.64,-2.46,-2.4,-4.47,-4.73,-5.41 V5 c0,1.1,-0.9,2,-2,2 h-2 v2 c0,0.55,-0.45,1,-1,1 H8 " +
                "v2 h2 v3 H9 l-4.79,-4.79 C4.08,10.79,4,11.38,4,12 C4,16.41,7.59,20,12,20 Z",
        )
    }

    val filledTune: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Tune",
            "M3,17 v2 h6 v-2 L3,17 Z M3,5 v2 h10 L13,5 L3,5 Z M13,21 v-2 h8 v-2 h-8 v-2 h-2 v6 h2 Z " +
                "M7,9 v2 L3,11 v2 h4 v2 h2 L9,9 L7,9 Z M21,13 v-2 L11,11 v2 h10 Z M15,9 h2 L17,7 h4 L21,5 " +
                "h-4 L17,3 h-2 v6 Z",
        )
    }

    val filledViewDay: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.ViewDay",
            "M2,21 h19 v-3 H2 v3 Z M20,8 H3 c-0.55,0,-1,0.45,-1,1 v6 c0,0.55,0.45,1,1,1 h17 " +
                "c0.55,0,1,-0.45,1,-1 V9 c0,-0.55,-0.45,-1,-1,-1 Z M2,3 v3 h19 V3 H2 Z",
        )
    }

    val filledVisibility: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.Visibility",
            "M12,4.5 C7,4.5,2.73,7.61,1,12 c1.73,4.39,6,7.5,11,7.5 s9.27,-3.11,11,-7.5 " +
                "c-1.73,-4.39,-6,-7.5,-11,-7.5 Z M12,17 c-2.76,0,-5,-2.24,-5,-5 s2.24,-5,5,-5 s5,2.24,5,5 " +
                "s-2.24,5,-5,5 Z M12,9 c-1.66,0,-3,1.34,-3,3 s1.34,3,3,3 s3,-1.34,3,-3 s-1.34,-3,-3,-3 Z",
        )
    }

    val filledVisibilityOff: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.VisibilityOff",
            "M12,7 c2.76,0,5,2.24,5,5 c0,0.65,-0.13,1.26,-0.36,1.83 l2.92,2.92 " +
                "c1.51,-1.26,2.7,-2.89,3.43,-4.75 c-1.73,-4.39,-6,-7.5,-11,-7.5 " +
                "c-1.4,0,-2.74,0.25,-3.98,0.7 l2.16,2.16 C10.74,7.13,11.35,7,12,7 Z M2,4.27 l2.28,2.28 " +
                "l0.46,0.46 C3.08,8.3,1.78,10.02,1,12 c1.73,4.39,6,7.5,11,7.5 c1.55,0,3.03,-0.3,4.38,-0.84 " +
                "l0.42,0.42 L19.73,22 L21,20.73 L3.27,3 L2,4.27 Z M7.53,9.8 l1.55,1.55 " +
                "c-0.05,0.21,-0.08,0.43,-0.08,0.65 c0,1.66,1.34,3,3,3 c0.22,0,0.44,-0.03,0.65,-0.08 " +
                "l1.55,1.55 c-0.67,0.33,-1.41,0.53,-2.2,0.53 c-2.76,0,-5,-2.24,-5,-5 " +
                "c0,-0.79,0.2,-1.53,0.53,-2.2 Z M11.84,9.02 l3.15,3.15 l0.02,-0.16 c0,-1.66,-1.34,-3,-3,-3 " +
                "l-0.17,0.01 Z",
        )
    }

    val outlinedFlag: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Outlined.Flag",
            "M12.36,6 l0.4,2 H18 v6 h-3.36 l-0.4,-2 H7 V6 h5.36 M14,4 H5 v17 h2 v-7 h5.6 l0.4,2 h7 V6 " +
                "h-5.6 L14,4 Z",
        )
    }

    val outlinedMail: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Outlined.Mail",
            "M22,6 c0,-1.1,-0.9,-2,-2,-2 L4,4 c-1.1,0,-2,0.9,-2,2 v12 c0,1.1,0.9,2,2,2 h16 " +
                "c1.1,0,2,-0.9,2,-2 L22,6 Z M20,6 l-8,4.99 L4,6 h16 Z M20,18 L4,18 L4,8 l8,5 l8,-5 v10 Z",
        )
    }

    val outlinedDeleteForever: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Outlined.DeleteForever",
            "M14.12,10.47 L12,12.59 l-2.13,-2.12 l-1.41,1.41 L10.59,14 l-2.12,2.12 l1.41,1.41 L12,15.41 " +
                "l2.12,2.12 l1.41,-1.41 L13.41,14 l2.12,-2.12 Z M15.5,4 l-1,-1 h-5 l-1,1 H5 v2 h14 V4 Z " +
                "M6,19 c0,1.1,0.9,2,2,2 h8 c1.1,0,2,-0.9,2,-2 V7 H6 v12 Z M8,9 h8 v10 H8 V9 Z",
        )
    }

    val outlinedDoneAll: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Outlined.DoneAll",
            "M18,7 l-1.41,-1.41 l-6.34,6.34 l1.41,1.41 L18,7 Z M22.24,5.59 L11.66,16.17 L7.48,12 l-1.41,1.41 " +
                "L11.66,19 l12,-12 l-1.42,-1.41 Z M0.41,13.41 L6,19 l1.41,-1.41 L1.83,12 L0.41,13.41 Z",
        )
    }

    val outlinedDrafts: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Outlined.Drafts",
            "M21.99,8 c0,-0.72,-0.37,-1.35,-0.94,-1.7 L12,1 L2.95,6.3 C2.38,6.65,2,7.28,2,8 v10 " +
                "c0,1.1,0.9,2,2,2 h16 c1.1,0,2,-0.9,2,-2 l-0.01,-10 Z M19.99,8 v0.01 L12,13 L4,8 l8,-4.68 " +
                "L19.99,8 Z M4,18 v-7.66 l8,5.02 l7.99,-4.99 L20,18 H4 Z",
        )
    }

    val outlinedMarkEmailUnread: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Outlined.MarkEmailUnread",
            "M22,8.98 V18 c0,1.1,-0.9,2,-2,2 H4 c-1.1,0,-2,-0.9,-2,-2 L2.01,6 C2.01,4.9,2.9,4,4,4 h10.1 " +
                "C14.04,4.32,14,4.66,14,5 s0.04,0.68,0.1,1 H4 l8,5 l3.67,-2.29 c0.47,0.43,1.02,0.76,1.63,0.98 " +
                "L12,13 L4,8 v10 h16 V9.9 C20.74,9.75,21.42,9.42,22,8.98 Z M16,5 c0,1.66,1.34,3,3,3 " +
                "s3,-1.34,3,-3 s-1.34,-3,-3,-3 S16,3.34,16,5 Z",
        )
    }

    val outlinedRestoreFromTrash: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Outlined.RestoreFromTrash",
            "M15.5,4 l-1,-1 h-5 l-1,1 H5 v2 h14 V4 Z M6,19 c0,1.1,0.9,2,2,2 h8 c1.1,0,2,-0.9,2,-2 V7 H6 v12 Z " +
                "m2,-5 V9 h8 v10 H8 v-5 Z m2,4 h4 v-4 h2 l-4,-4 l-4,4 h2 Z",
        )
    }

    // From @material-design-icons/svg 0.14.15 (Apache License 2.0), the same Material icon set.
    val autoMirroredMenuBook: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "AutoMirrored.Filled.MenuBook",
            "M21 5c-1.11-.35-2.33-.5-3.5-.5-1.95 0-4.05.4-5.5 1.5-1.45-1.1-3.55-1.5-5.5-1.5S2.45 4.9 1 6v14.65" +
                "c0 .25.25.5.5.5.1 0 .15-.05.25-.05C3.1 20.45 5.05 20 6.5 20c1.95 0 4.05.4 5.5 1.5 1.35-.85 3.8-1.5 " +
                "5.5-1.5 1.65 0 3.35.3 4.75 1.05.1.05.15.05.25.05.25 0 .5-.25.5-.5V6c-.6-.45-1.25-.75-2-1zm0 13.5" +
                "c-1.1-.35-2.3-.5-3.5-.5-1.7 0-4.15.65-5.5 1.5V8c1.35-.85 3.8-1.5 5.5-1.5 1.2 0 2.4.15 3.5.5v11.5z",
            "M17.5 10.5c.88 0 1.73.09 2.5.26V9.24c-.79-.15-1.64-.24-2.5-.24-1.7 0-3.24.29-4.5.83v1.66" +
                "c1.13-.64 2.7-.99 4.5-.99zM13 12.49v1.66c1.13-.64 2.7-.99 4.5-.99.88 0 1.73.09 2.5.26V11.9" +
                "c-.79-.15-1.64-.24-2.5-.24-1.7 0-3.24.3-4.5.83zm4.5 1.84c-1.7 0-3.24.29-4.5.83v1.66" +
                "c1.13-.64 2.7-.99 4.5-.99.88 0 1.73.09 2.5.26v-1.52c-.79-.16-1.64-.24-2.5-.24z",
            autoMirror = true,
        )
    }

    val filledSportsEsports: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        appIcon(
            "Filled.SportsEsports",
            "m21.58 16.09-1.09-7.66A3.996 3.996 0 0 0 16.53 5H7.47C5.48 5 3.79 6.46 3.51 8.43l-1.09 7.66" +
                "a2.545 2.545 0 0 0 4.32 2.16L9 16h6l2.25 2.25c.48.48 1.13.75 1.8.75 1.56 0 2.75-1.37 2.53-2.91z" +
                "M11 11H9v2H8v-2H6v-1h2V8h1v2h2v1zm4-1c-.55 0-1-.45-1-1s.45-1 1-1 1 .45 1 1-.45 1-1 1z" +
                "m2 3c-.55 0-1-.45-1-1s.45-1 1-1 1 .45 1 1-.45 1-1 1z",
        )
    }
}
