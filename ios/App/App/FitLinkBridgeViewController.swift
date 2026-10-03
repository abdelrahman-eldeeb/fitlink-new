import UIKit
import Capacitor

/// The app's web view controller (set on Main.storyboard). It exists only to
/// register FitLink's own local plugins, which Capacitor cannot discover by
/// itself the way it finds npm plugins.
class FitLinkBridgeViewController: CAPBridgeViewController {
    override open func capacitorDidLoad() {
        // Apple Health steps — "FitLinkHealth" in src/lib/health/nativeBridge.ts.
        bridge?.registerPluginInstance(FitLinkHealthPlugin())
    }
}
