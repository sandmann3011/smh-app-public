import Shared
import SwiftUI

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(PushDelegate.self) private var pushDelegate

    init() {
        // Ende-zu-Ende-Chat: Kryptografie über LibSignalClient, Logik gemeinsam (shared)
        SignalBridge.install()
        SocialBridge.install()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                // smhapp://… aus E-Mails und von der Aktivierungsseite
                .onOpenURL { url in IosPushKt.onDeepLink(url: url.absoluteString) }
        }
    }
}
