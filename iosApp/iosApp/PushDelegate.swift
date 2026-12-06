import Shared
import UIKit
import UserNotifications

// Push-Benachrichtigungen über APNs: Erlaubnis einholen, Gerätetoken an den gemeinsamen Code
// geben (der es beim Server anmeldet) und beim Antippen den betroffenen Chat öffnen.
final class PushDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {

    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil) -> Bool {
        let center = UNUserNotificationCenter.current()
        center.delegate = self
        center.requestAuthorization(options: [.alert, .sound, .badge]) { granted, error in
            NSLog("Push: Mitteilungen erlaubt=%@ %@", "\(granted)", error.map { "\($0)" } ?? "")
            guard granted else { return }
            DispatchQueue.main.async { application.registerForRemoteNotifications() }
        }
        return true
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        let token = deviceToken.map { String(format: "%02x", $0) }.joined()
        NSLog("Push: APNs-Token erhalten (%@…)", String(token.prefix(8)))
        #if DEBUG
        let sandbox = true    // Entwicklungsbuilds nutzen die APNs-Testumgebung
        #else
        let sandbox = false   // TestFlight und App Store
        #endif
        IosPushKt.onApnsToken(token: token, sandbox: sandbox)
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
        NSLog("Push: Registrierung fehlgeschlagen: %@", "\(error)")
    }

    // Auch bei geöffneter App als Banner zeigen
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        completionHandler([.banner, .sound, .list])
    }

    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                withCompletionHandler completionHandler: @escaping () -> Void) {
        let info = response.notification.request.content.userInfo
        let chatId = Int(info["chatId"] as? String ?? "") ?? (info["chatId"] as? Int ?? 0)
        IosPushKt.onPushOpened(chatId: Int32(chatId))
        completionHandler()
    }
}
