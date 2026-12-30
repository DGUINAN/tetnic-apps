import SwiftUI
import TetnicShared

/// The iPhone side of the app: one screen, drawn by the shared code, and the links that open it.
@main
struct TetnicApp: App {
    var body: some Scene {
        WindowGroup {
            Screen()
                .ignoresSafeArea()
                .preferredColorScheme(.dark)
                .onOpenURL { MainKt.handLink(link: $0.absoluteString) }
        }
    }
}

/// (Apple's Context is written out in full: the shared code has a type of that name too.)
private struct Screen: UIViewControllerRepresentable {
    typealias Apples = UIViewControllerRepresentableContext<Screen>
    func makeUIViewController(context: Apples) -> UIViewController { MainKt.mainViewController() }
    func updateUIViewController(_ screen: UIViewController, context: Apples) {}
}
