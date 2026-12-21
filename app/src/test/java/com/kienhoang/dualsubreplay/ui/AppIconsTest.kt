package com.kienhoang.dualsubreplay.ui

import androidx.compose.material.icons.Icons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppIconsTest {
    @Test
    fun allLocalExtendedIconsBuildValid24DpVectors() {
        val icons =
            listOf(
                Triple("Icons.AutoMirrored.Filled.MenuBook", Icons.AutoMirrored.Filled.MenuBook, true),
                Triple("Icons.AutoMirrored.Filled.OpenInNew", Icons.AutoMirrored.Filled.OpenInNew, true),
                Triple("Icons.AutoMirrored.Filled.Subject", Icons.AutoMirrored.Filled.Subject, true),
                Triple("Icons.AutoMirrored.Filled.Undo", Icons.AutoMirrored.Filled.Undo, true),
                Triple("Icons.AutoMirrored.Filled.VolumeUp", Icons.AutoMirrored.Filled.VolumeUp, true),
                Triple("Icons.Filled.AddComment", Icons.Filled.AddComment, false),
                Triple("Icons.Filled.ArrowDownward", Icons.Filled.ArrowDownward, false),
                Triple("Icons.Filled.ArrowUpward", Icons.Filled.ArrowUpward, false),
                Triple("Icons.Filled.AutoAwesome", Icons.Filled.AutoAwesome, false),
                Triple("Icons.Filled.AutoFixHigh", Icons.Filled.AutoFixHigh, false),
                Triple("Icons.Filled.AutoStories", Icons.Filled.AutoStories, false),
                Triple("Icons.Filled.PictureInPicture", Icons.Filled.PictureInPicture, false),
                Triple("Icons.Filled.BookmarkAdd", Icons.Filled.BookmarkAdd, false),
                Triple("Icons.Filled.BookmarkAdded", Icons.Filled.BookmarkAdded, false),
                Triple("Icons.Filled.BugReport", Icons.Filled.BugReport, false),
                Triple("Icons.Filled.Celebration", Icons.Filled.Celebration, false),
                Triple("Icons.Filled.CheckBox", Icons.Filled.CheckBox, false),
                Triple("Icons.Filled.CheckBoxOutlineBlank", Icons.Filled.CheckBoxOutlineBlank, false),
                Triple("Icons.Filled.Checklist", Icons.Filled.Checklist, false),
                Triple("Icons.Filled.ClosedCaption", Icons.Filled.ClosedCaption, false),
                Triple("Icons.Filled.CloudOff", Icons.Filled.CloudOff, false),
                Triple("Icons.Filled.ColorLens", Icons.Filled.ColorLens, false),
                Triple("Icons.Filled.ContentCopy", Icons.Filled.ContentCopy, false),
                Triple("Icons.Filled.Description", Icons.Filled.Description, false),
                Triple("Icons.Filled.Diamond", Icons.Filled.Diamond, false),
                Triple("Icons.Filled.Download", Icons.Filled.Download, false),
                Triple("Icons.Filled.EmojiEvents", Icons.Filled.EmojiEvents, false),
                Triple("Icons.Filled.ErrorOutline", Icons.Filled.ErrorOutline, false),
                Triple("Icons.Filled.ExpandLess", Icons.Filled.ExpandLess, false),
                Triple("Icons.Filled.ExpandMore", Icons.Filled.ExpandMore, false),
                Triple("Icons.Filled.Extension", Icons.Filled.Extension, false),
                Triple("Icons.Filled.FastForward", Icons.Filled.FastForward, false),
                Triple("Icons.Filled.Fullscreen", Icons.Filled.Fullscreen, false),
                Triple("Icons.Filled.History", Icons.Filled.History, false),
                Triple("Icons.Filled.Image", Icons.Filled.Image, false),
                Triple("Icons.Filled.Insights", Icons.Filled.Insights, false),
                Triple("Icons.Filled.Key", Icons.Filled.Key, false),
                Triple("Icons.Filled.Language", Icons.Filled.Language, false),
                Triple("Icons.Filled.Lightbulb", Icons.Filled.Lightbulb, false),
                Triple("Icons.Filled.ManageAccounts", Icons.Filled.ManageAccounts, false),
                Triple("Icons.Filled.MilitaryTech", Icons.Filled.MilitaryTech, false),
                Triple("Icons.Filled.MoreHoriz", Icons.Filled.MoreHoriz, false),
                Triple("Icons.Filled.MusicNote", Icons.Filled.MusicNote, false),
                Triple("Icons.Filled.OndemandVideo", Icons.Filled.OndemandVideo, false),
                Triple("Icons.Filled.Palette", Icons.Filled.Palette, false),
                Triple("Icons.Filled.PictureAsPdf", Icons.Filled.PictureAsPdf, false),
                Triple("Icons.Filled.Psychology", Icons.Filled.Psychology, false),
                Triple("Icons.Filled.Public", Icons.Filled.Public, false),
                Triple("Icons.Filled.RecordVoiceOver", Icons.Filled.RecordVoiceOver, false),
                Triple("Icons.Filled.Remove", Icons.Filled.Remove, false),
                Triple("Icons.Filled.RepeatOne", Icons.Filled.RepeatOne, false),
                Triple("Icons.Filled.Replay", Icons.Filled.Replay, false),
                Triple("Icons.Filled.School", Icons.Filled.School, false),
                Triple("Icons.Filled.Science", Icons.Filled.Science, false),
                Triple("Icons.Filled.Screenshot", Icons.Filled.Screenshot, false),
                Triple("Icons.Filled.Security", Icons.Filled.Security, false),
                Triple("Icons.Filled.SettingsBackupRestore", Icons.Filled.SettingsBackupRestore, false),
                Triple("Icons.Filled.Shield", Icons.Filled.Shield, false),
                Triple("Icons.Filled.SkipNext", Icons.Filled.SkipNext, false),
                Triple("Icons.Filled.SkipPrevious", Icons.Filled.SkipPrevious, false),
                Triple("Icons.Filled.SportsEsports", Icons.Filled.SportsEsports, false),
                Triple("Icons.Filled.Stop", Icons.Filled.Stop, false),
                Triple("Icons.Filled.Style", Icons.Filled.Style, false),
                Triple("Icons.Filled.Subtitles", Icons.Filled.Subtitles, false),
                Triple("Icons.Filled.SystemUpdate", Icons.Filled.SystemUpdate, false),
                Triple("Icons.Filled.Tab", Icons.Filled.Tab, false),
                Triple("Icons.Filled.TextFields", Icons.Filled.TextFields, false),
                Triple("Icons.Filled.Translate", Icons.Filled.Translate, false),
                Triple("Icons.Filled.TravelExplore", Icons.Filled.TravelExplore, false),
                Triple("Icons.Filled.Tune", Icons.Filled.Tune, false),
                Triple("Icons.Filled.ViewDay", Icons.Filled.ViewDay, false),
                Triple("Icons.Filled.Visibility", Icons.Filled.Visibility, false),
                Triple("Icons.Filled.VisibilityOff", Icons.Filled.VisibilityOff, false),
                Triple("Icons.Outlined.Flag", Icons.Outlined.Flag, false),
                Triple("Icons.Outlined.Mail", Icons.Outlined.Mail, false),
                Triple("Icons.Outlined.DeleteForever", Icons.Outlined.DeleteForever, false),
                Triple("Icons.Outlined.DoneAll", Icons.Outlined.DoneAll, false),
                Triple("Icons.Outlined.Drafts", Icons.Outlined.Drafts, false),
                Triple("Icons.Outlined.MarkEmailUnread", Icons.Outlined.MarkEmailUnread, false),
                Triple("Icons.Outlined.RestoreFromTrash", Icons.Outlined.RestoreFromTrash, false),
            )
        assertEquals(80, icons.size)
        icons.forEach { (label, vector, expectedMirror) ->
            assertEquals("$label width", 24f, vector.viewportWidth, 0.001f)
            assertEquals("$label height", 24f, vector.viewportHeight, 0.001f)
            assertEquals("$label autoMirror", expectedMirror, vector.autoMirror)
            assertTrue("$label has paths", vector.root.size > 0)
        }
    }
}
