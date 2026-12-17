package com.shadowlord.codeide.lsp

import org.eclipse.lsp4j.ClientCapabilities
import org.eclipse.lsp4j.CompletionItem
import org.eclipse.lsp4j.CompletionParams
import org.eclipse.lsp4j.DefinitionParams
import org.eclipse.lsp4j.DidChangeTextDocumentParams
import org.eclipse.lsp4j.DidCloseTextDocumentParams
import org.eclipse.lsp4j.DidOpenTextDocumentParams
import org.eclipse.lsp4j.Hover
import org.eclipse.lsp4j.HoverParams
import org.eclipse.lsp4j.InitializeParams
import org.eclipse.lsp4j.InitializeResult
import org.eclipse.lsp4j.InitializedParams
import org.eclipse.lsp4j.Location
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.PublishDiagnosticsParams
import org.eclipse.lsp4j.TextDocumentContentChangeEvent
import org.eclipse.lsp4j.TextDocumentIdentifier
import org.eclipse.lsp4j.TextDocumentItem
import org.eclipse.lsp4j.VersionedTextDocumentIdentifier
import org.eclipse.lsp4j.jsonrpc.Launcher
import org.eclipse.lsp4j.services.LanguageServer
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * Generic Universal Language Server Protocol (LSP) Controller.
 * Communicates with any LSP server process over input/output streams using JSON-RPC 2.0.
 */
class GenericLspServer(
    val langId: String,
    private val onDiagnostics: (PublishDiagnosticsParams) -> Unit = {},
    private val onLog: (String) -> Unit = {},
) {
    private var server: LanguageServer? = null
    private var isInitialized = false
    private val openDocuments = HashMap<String, Int>() // URI -> version

    fun isReady(): Boolean = (isInitialized && server != null)

    fun start(inStream: InputStream, outStream: OutputStream, workspaceDir: File): CompletableFuture<InitializeResult> {
        val client = LspClientImpl(
            onDiagnostics = { onDiagnostics(it) },
            onLog = { onLog(it) }
        )

        val launcher = Launcher.Builder<LanguageServer>()
            .setLocalService(client)
            .setRemoteInterface(LanguageServer::class.java)
            .setInput(inStream)
            .setOutput(outStream)
            .create()

        val lspProxy = launcher.remoteProxy
        this.server = lspProxy
        launcher.startListening()

        val initParams = InitializeParams().apply {
            rootUri = workspaceDir.toURI().toString()
            capabilities = ClientCapabilities()
        }

        return lspProxy.initialize(initParams).thenApply { result ->
            lspProxy.initialized(InitializedParams())
            isInitialized = true
            onLog("LSP Server ($langId) initialized successfully!")
            result
        }
    }

    fun didOpen(file: File, languageId: String, content: String) {
        val lsp = server ?: return
        if (!isInitialized) return
        val uri = file.toURI().toString()
        openDocuments[uri] = 1
        val item = TextDocumentItem(uri, languageId, 1, content)
        lsp.textDocumentService.didOpen(DidOpenTextDocumentParams(item))
    }

    fun didChange(file: File, content: String) {
        val lsp = server ?: return
        if (!isInitialized) return
        val uri = file.toURI().toString()
        val nextVersion = (openDocuments[uri] ?: 0) + 1
        openDocuments[uri] = nextVersion

        val identifier = VersionedTextDocumentIdentifier(uri, nextVersion)
        val changes = listOf(TextDocumentContentChangeEvent(content))
        lsp.textDocumentService.didChange(DidChangeTextDocumentParams(identifier, changes))
    }

    fun didClose(file: File) {
        val lsp = server ?: return
        if (!isInitialized) return
        val uri = file.toURI().toString()
        openDocuments.remove(uri)
        lsp.textDocumentService.didClose(DidCloseTextDocumentParams(TextDocumentIdentifier(uri)))
    }

    fun requestCompletions(
        file: File,
        line: Int,
        column: Int
    ): CompletableFuture<List<CompletionItem>> {
        val lsp = server ?: return CompletableFuture.completedFuture(emptyList())
        if (!isInitialized) return CompletableFuture.completedFuture(emptyList())

        val uri = file.toURI().toString()
        val params = CompletionParams(TextDocumentIdentifier(uri), Position(line, column))

        return lsp.textDocumentService.completion(params).thenApply { either ->
            if (either == null) emptyList()
            else if (either.isLeft) either.left
            else either.right.items
        }.exceptionally {
            emptyList()
        }
    }

    fun requestHover(file: File, line: Int, column: Int): CompletableFuture<Hover?> {
        val lsp = server ?: return CompletableFuture.completedFuture(null)
        if (!isInitialized) return CompletableFuture.completedFuture(null)

        val uri = file.toURI().toString()
        val params = HoverParams(TextDocumentIdentifier(uri), Position(line, column))
        return lsp.textDocumentService.hover(params)
    }

    fun requestDefinition(file: File, line: Int, column: Int): CompletableFuture<List<Location>> {
        val lsp = server ?: return CompletableFuture.completedFuture(emptyList())
        if (!isInitialized) return CompletableFuture.completedFuture(emptyList())

        val uri = file.toURI().toString()
        val params = DefinitionParams(TextDocumentIdentifier(uri), Position(line, column))
        return lsp.textDocumentService.definition(params).thenApply { either ->
            if (either == null) emptyList()
            else if (either.isLeft) either.left
            else emptyList()
        }
    }

    fun stop() {
        try {
            server?.shutdown()?.get(2, TimeUnit.SECONDS)
            server?.exit()
        } catch (e: Exception) {
            onLog("Error stopping LSP server ($langId): ${e.message}")
        } finally {
            server = null
            isInitialized = false
            openDocuments.clear()
        }
    }
}
