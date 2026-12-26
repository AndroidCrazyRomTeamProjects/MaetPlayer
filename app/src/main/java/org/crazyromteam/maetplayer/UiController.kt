package org.crazyromteam.maetplayer

import android.app.Activity
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View

/** Player/editor logic shared by native and OneUI activity hosts. */
internal abstract class UiController(protected val activity: Activity) : ContextWrapper(activity) {
    private val documentResults = mutableMapOf<Int, (Uri?) -> Unit>()
    private var nextRequest = 5000

    protected fun <T : View> findViewById(id: Int): T = activity.findViewById(id)
    protected fun runOnUiThread(action: () -> Unit) = activity.runOnUiThread(action)
    protected val intent: Intent get() = activity.intent
    protected fun finish() = activity.finish()

    protected fun <I> registerForActivityResult(contract: DocumentContract<I>, callback: (Uri?) -> Unit): DocumentLauncher<I> {
        val request = nextRequest++
        documentResults[request] = callback
        return DocumentLauncher { input -> activity.startActivityForResult(contract.createIntent(input), request) }
    }

    fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        documentResults[requestCode]?.invoke(if (resultCode == Activity.RESULT_OK) data?.data else null)
    }

    open fun onCreate(savedInstanceState: Bundle?) {}
    open fun onSaveInstanceState(outState: Bundle) {}
    open fun onPause() {}
    open fun onDestroy() {}
    open fun onBackPressed(): Boolean = false

    protected fun editorIntent(): Intent = Intent().setClassName(packageName,
        "$packageName.${if (OneUiAppearance.isOneUi) "SpiEditorActivity" else "DeviceEditorActivity"}")
}

internal class DocumentLauncher<I>(private val open: (I) -> Unit) {
    fun launch(input: I) = open(input)
}

internal fun interface DocumentContract<I> {
    fun createIntent(input: I): Intent
}

/** Platform document intents work on API 21 without initializing newer AndroidX UI code. */
internal object DocumentContracts {
    class OpenDocumentTree : DocumentContract<Uri?> {
        override fun createIntent(input: Uri?) = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
    }
    class OpenDocument : DocumentContract<Array<String>> {
        override fun createIntent(input: Array<String>) = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, input)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
    }
    class GetContent : DocumentContract<String> {
        override fun createIntent(input: String) = Intent(Intent.ACTION_GET_CONTENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType(input)
    }
    class CreateDocument(private val mimeType: String) : DocumentContract<String> {
        override fun createIntent(input: String) = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType(mimeType).putExtra(Intent.EXTRA_TITLE, input)
    }
}
