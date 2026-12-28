package digital.tonima.kairos.shared

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.window.ComposeUIViewController
import digital.tonima.kairos.shared.platform.createPlatformServices
import digital.tonima.kairos.shared.state.KairosAppController
import digital.tonima.kairos.shared.ui.KairosMultiplatformApp
import platform.UIKit.UIViewController

fun mainViewController(): UIViewController =
    ComposeUIViewController {
        val scope = rememberCoroutineScope()
        val controller =
            remember {
                val services = createPlatformServices()
                KairosAppController(services = services, scope = scope)
            }
        KairosMultiplatformApp(controller = controller)
    }
