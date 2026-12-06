import SwiftUI
import UIKit
import Shared

// Bindet die gemeinsame Compose-Multiplatform-Oberfläche (shared/SmhApp.kt) ein.
struct ComposeView: UIViewControllerRepresentable {
    // Context explizit aus SwiftUI – das Shared-Framework hat einen eigenen Typ "Context".
    func makeUIViewController(context: UIViewControllerRepresentableContext<ComposeView>) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: UIViewControllerRepresentableContext<ComposeView>) {}
}

struct ContentView: View {
    var body: some View {
        ComposeView()
            .ignoresSafeArea()
    }
}
