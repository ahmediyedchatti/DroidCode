package com.shadowlord.codeide.lsp

import org.eclipse.lsp4j.MessageActionItem
import org.eclipse.lsp4j.MessageParams
import org.eclipse.lsp4j.PublishDiagnosticsParams
import org.eclipse.lsp4j.ShowMessageRequestParams
import org.eclipse.lsp4j.services.LanguageClient
import java.util.concurrent.CompletableFuture

class LspClientImpl(
    private val onDiagnostics: (PublishDiagnosticsParams) -> Unit = {},
    private val onLog: (String) -> Unit = {}
) : LanguageClient {

    override fun telemetryEvent(objectParam: Any?) {}

    override fun publishDiagnostics(diagnostics: PublishDiagnosticsParams?) {
        diagnostics?.let { onDiagnostics(it) }
    }

    override fun showMessage(messageParams: MessageParams?) {
        messageParams?.message?.let { onLog("LSP ShowMessage: $it") }
    }

    override fun showMessageRequest(requestParams: ShowMessageRequestParams?): CompletableFuture<MessageActionItem> {
        return CompletableFuture.completedFuture(null)
    }

    override fun logMessage(message: MessageParams?) {
        message?.message?.let { onLog("LSP Log: $it") }
    }
}
