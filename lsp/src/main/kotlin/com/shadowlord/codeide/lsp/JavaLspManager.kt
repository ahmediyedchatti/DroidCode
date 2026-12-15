package com.shadowlord.codeide.lsp

import io.github.rosemoe.sora.lang.completion.CompletionItem
import org.eclipse.lsp4j.PublishDiagnosticsParams
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

object JavaLspManager {

    private var activeServer: JavaLspServer? = null
    private var diagnosticsListener: ((PublishDiagnosticsParams) -> Unit)? = null
    private var logListener: ((String) -> Unit)? = null

    fun setDiagnosticsListener(listener: (PublishDiagnosticsParams) -> Unit) {
        this.diagnosticsListener = listener
    }

    fun setLogListener(listener: (String) -> Unit) {
        this.logListener = listener
    }

    fun isRunning(): Boolean = activeServer?.isReady() == true

    fun startServer(inStream: InputStream, outStream: OutputStream, workspaceDir: File) {
        stopServer()
        val server = JavaLspServer(
            onDiagnostics = { diagnosticsListener?.invoke(it) },
            onLog = { logListener?.invoke(it) }
        )
        activeServer = server
        server.start(inStream, outStream, workspaceDir)
    }

    fun stopServer() {
        activeServer?.stop()
        activeServer = null
    }

    fun onDocumentOpened(file: File, content: String) {
        activeServer?.didOpen(file, content)
    }

    fun onDocumentChanged(file: File, content: String) {
        activeServer?.didChange(file, content)
    }

    fun onDocumentClosed(file: File) {
        activeServer?.didClose(file)
    }

    fun provideCompletions(file: File, line: Int, column: Int, prefixLength: Int): List<CompletionItem> {
        val server = activeServer ?: return emptyList()
        if (!server.isReady()) return emptyList()

        return try {
            val future = server.requestCompletions(file, line, column)
            val lspItems = future.get(800, TimeUnit.MILLISECONDS)
            lspItems.map { LspCompletionConverter.convert(it, prefixLength) }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
