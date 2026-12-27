// Adapted from NuvioMobile c607973 (GPL-3.0). See NUVIO.md.
package com.nuvio.app.features.plugins.runtime

import com.dokar.quickjs.quickJs
import com.nuvio.app.features.plugins.runtime.crypto.CryptoBridge
import com.nuvio.app.features.plugins.runtime.dom.DomBridge
import com.nuvio.app.features.plugins.runtime.host.HostFunctions
import com.nuvio.app.features.plugins.runtime.js.JsBindings
import com.nuvio.app.features.plugins.runtime.network.FetchBridge
import com.nuvio.app.features.plugins.runtime.network.UrlBridge
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers

// A fresh JS context per query. Only the registered host functions are visible to providers.
internal suspend fun runProvider(code: String, id: String, args: String): String {
    val result = CompletableDeferred<String>()
    val dom = DomBridge()
    try {
        return quickJs(Dispatchers.Default) {
            memoryLimit = 32L * 1024 * 1024
            evaluationTimeoutMillis = 15_000L
            HostFunctions(id, "{}", args) { result.complete(it) }.register(this)
            FetchBridge().register(this)
            UrlBridge().register(this)
            CryptoBridge().register(this)
            dom.register(this)
            evaluate<Any?>(JsBindings.staticPolyfillCode)
            evaluate<Any?>("var module = { exports: {} }; var exports = module.exports; (function(){\n$code\n})();")
            evaluate<Any?>(JsBindings.staticCallCode)
            result.await()
        }
    } finally {
        dom.clear()
    }
}
