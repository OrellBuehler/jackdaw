import Foundation
import WidgetKit

@MainActor
final class WidgetPublisher {
    static let shared = WidgetPublisher()

    private var task: Task<Void, Never>?
    private var published: WidgetInfo?

    func start() {
        guard task == nil else { return }
        task = Task {
            await SDKClient.shared.watchWidget { [weak self] info in
                self?.publish(info)
            }
        }
    }

    private func publish(_ info: WidgetInfo) {
        guard info != published, WidgetShelf.write(info) else { return }
        published = info
        WidgetCenter.shared.reloadAllTimelines()
    }
}
