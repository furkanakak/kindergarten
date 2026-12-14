import SwiftUI
import UIKit
import ComposeApp

/// Kotlin tarafındaki `MainViewController()` fonksiyonunu SwiftUI içine yerleştirir.
/// Uygulamanın tamamı Compose ile yazıldığı için Swift tarafında başka kod yoktur.
struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    var body: some View {
        ComposeView().ignoresSafeArea()
    }
}
