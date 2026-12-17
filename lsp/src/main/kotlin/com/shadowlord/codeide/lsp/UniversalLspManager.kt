package com.shadowlord.codeide.lsp

import io.github.rosemoe.sora.lang.completion.CompletionItem
import org.eclipse.lsp4j.PublishDiagnosticsParams
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Universal Multi-Language Language Server Protocol (LSP) Manager.
 * Supports Java (jdtls), C/C++ (clangd), Python (pylsp), JS/TS (tsserver), Go (gopls), Rust (rust-analyzer), Dart (dart), etc.
 */
object UniversalLspManager {

    private val activeServers = ConcurrentHashMap<String, GenericLspServer>()
    private var diagnosticsListener: ((String, PublishDiagnosticsParams) -> Unit)? = null
    private var logListener: ((String, String) -> Unit)? = null

    fun setDiagnosticsListener(listener: (langId: String, PublishDiagnosticsParams) -> Unit) {
        this.diagnosticsListener = listener
    }

    fun setLogListener(listener: (langId: String, String) -> Unit) {
        this.logListener = listener
    }

    fun isRunning(langId: String): Boolean {
        return activeServers[langId]?.isReady() == true
    }

    fun startServer(
        langId: String,
        inStream: InputStream,
        outStream: OutputStream,
        workspaceDir: File,
    ) {
        stopServer(langId)
        val server = GenericLspServer(
            langId = langId,
            onDiagnostics = { diagnosticsListener?.invoke(langId, it) },
            onLog = { logListener?.invoke(langId, it) }
        )
        activeServers[langId] = server
        server.start(inStream, outStream, workspaceDir)
    }

    fun stopServer(langId: String) {
        activeServers.remove(langId)?.stop()
    }

    fun stopAll() {
        activeServers.keys.toList().forEach { stopServer(it) }
    }

    fun onDocumentOpened(file: File, langId: String, content: String) {
        activeServers[langId]?.didOpen(file, langId, content)
    }

    fun onDocumentChanged(file: File, langId: String, content: String) {
        activeServers[langId]?.didChange(file, content)
    }

    fun onDocumentClosed(file: File, langId: String) {
        activeServers[langId]?.didClose(file)
    }

    fun provideCompletions(
        file: File,
        langId: String,
        line: Int,
        column: Int,
        prefixLength: Int
    ): List<CompletionItem> {
        val server = activeServers[langId] ?: return emptyList()
        if (!server.isReady()) return emptyList()

        return try {
            val future = server.requestCompletions(file, line, column)
            val lspItems = future.get(800, TimeUnit.MILLISECONDS)
            lspItems.map { LspCompletionConverter.convert(it, prefixLength) }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
