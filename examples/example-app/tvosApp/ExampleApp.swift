import SwiftUI
import SharedExampleApp

// Compose Multiplatform doesn't support tvOS, so this app has a SwiftUI UI that calls the shared
// Kotlin examples.
@main
struct TvOSApp: App {
    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}

struct ContentView: View {
    @State private var running = false
    @State private var status = "Press the button to send example spans and logs."

    var body: some View {
        VStack(spacing: 40) {
            Text("OpenTelemetry Kotlin Example")
                .font(.title)
            Button(running ? "Running..." : "Run examples") {
                running = true
                status = "Running examples..."
                TvosExamplesKt.runTvosExamples { summary in
                    status = summary
                    running = false
                }
            }
            .disabled(running)
            Text(status)
                .multilineTextAlignment(.center)
        }
        .padding()
    }
}
