package com.apex.browser.engine

import android.content.Context
import android.net.Uri
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoSession

/**
 * Wraps a GeckoView prompt so the Compose layer can render it as a dialog and
 * complete it later. Every request must eventually be confirmed or dismissed,
 * otherwise the page stays blocked.
 */
sealed class PromptRequest {
    abstract val title: String?
    abstract fun dismiss()

    class Alert(private val prompt: GeckoSession.PromptDelegate.AlertPrompt) : PromptRequest() {
        override val title: String? get() = prompt.title
        val message: String? get() = prompt.message
        override fun dismiss() {
            prompt.dismiss()
        }
    }

    class Confirm(private val prompt: GeckoSession.PromptDelegate.ButtonPrompt) : PromptRequest() {
        override val title: String? get() = prompt.title
        val message: String? get() = prompt.message

        fun confirm(allow: Boolean) {
            prompt.confirm(
                if (allow) GeckoSession.PromptDelegate.ButtonPrompt.Type.POSITIVE
                else GeckoSession.PromptDelegate.ButtonPrompt.Type.NEGATIVE
            )
        }

        override fun dismiss() {
            prompt.dismiss()
        }
    }

    class Text(private val prompt: GeckoSession.PromptDelegate.TextPrompt) : PromptRequest() {
        override val title: String? get() = prompt.title
        val message: String? get() = prompt.message
        val defaultValue: String? get() = prompt.defaultValue

        fun confirm(text: String) {
            prompt.confirm(text)
        }

        override fun dismiss() {
            prompt.dismiss()
        }
    }

    class Choice(private val prompt: GeckoSession.PromptDelegate.ChoicePrompt) : PromptRequest() {
        override val title: String? get() = prompt.title
        val message: String? get() = prompt.message
        val type: Int get() = prompt.type
        val choices: Array<GeckoSession.PromptDelegate.ChoicePrompt.Choice> get() = prompt.choices

        val isMultiple: Boolean
            get() = type == GeckoSession.PromptDelegate.ChoicePrompt.Type.MULTIPLE

        fun confirm(choice: GeckoSession.PromptDelegate.ChoicePrompt.Choice) {
            prompt.confirm(choice)
        }

        fun confirm(selected: List<GeckoSession.PromptDelegate.ChoicePrompt.Choice>) {
            prompt.confirm(selected.toTypedArray())
        }

        override fun dismiss() {
            prompt.dismiss()
        }
    }

    class Auth(private val prompt: GeckoSession.PromptDelegate.AuthPrompt) : PromptRequest() {
        override val title: String? get() = prompt.title
        val message: String? get() = prompt.message

        fun confirm(username: String, password: String) {
            prompt.confirm(username, password)
        }

        override fun dismiss() {
            prompt.dismiss()
        }
    }

    class Popup(private val prompt: GeckoSession.PromptDelegate.PopupPrompt) : PromptRequest() {
        override val title: String? get() = prompt.title
        val targetUri: String? get() = prompt.targetUri

        fun confirm(allow: Boolean) {
            prompt.confirm(if (allow) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
        }

        override fun dismiss() {
            prompt.dismiss()
        }
    }

    class BeforeUnload(private val prompt: GeckoSession.PromptDelegate.BeforeUnloadPrompt) :
        PromptRequest() {
        override val title: String? get() = prompt.title

        fun confirm(allow: Boolean) {
            prompt.confirm(if (allow) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
        }

        override fun dismiss() {
            prompt.dismiss()
        }
    }

    class Repost(private val prompt: GeckoSession.PromptDelegate.RepostConfirmPrompt) :
        PromptRequest() {
        override val title: String? get() = prompt.title

        fun confirm(allow: Boolean) {
            prompt.confirm(if (allow) AllowOrDeny.ALLOW else AllowOrDeny.DENY)
        }

        override fun dismiss() {
            prompt.dismiss()
        }
    }

    class File(private val prompt: GeckoSession.PromptDelegate.FilePrompt) : PromptRequest() {
        override val title: String? get() = prompt.title
        val mimeTypes: Array<String> get() = prompt.mimeTypes ?: emptyArray()
        val isMultiple: Boolean
            get() = prompt.type == GeckoSession.PromptDelegate.FilePrompt.Type.MULTIPLE

        fun confirm(context: Context, uris: List<Uri>) {
            prompt.confirm(context, uris.toTypedArray())
        }

        override fun dismiss() {
            prompt.dismiss()
        }
    }
}
