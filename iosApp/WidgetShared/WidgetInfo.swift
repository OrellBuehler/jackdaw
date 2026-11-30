import Foundation

struct WidgetInfo: Codable, Equatable, Sendable {
    struct Counts: Codable, Equatable, Sendable {
        let dueCount: Int
        let streak: Int
        let reviewsToday: Int
    }

    struct Change: Codable, Equatable, Sendable {
        let at: Date
        let counts: Counts
    }

    let packCount: Int
    let dailyGoal: Int
    let counts: Counts
    let forecast: [Change]
    let forecastUntil: Date

    func counts(at date: Date) -> Counts {
        forecast.last { $0.at <= date }?.counts ?? counts
    }

    func timeline(from date: Date) -> [Change] {
        [Change(at: date, counts: counts(at: date))] + forecast.filter { $0.at > date }
    }
}

enum WidgetShelf {
    static let appGroup = "group.ch.orellbuehler.jackdaw"
    static let kind = "JackdawWidget"
    private static let fileName = "widget-snapshot.json"

    private static var fileURL: URL? {
        FileManager.default
            .containerURL(forSecurityApplicationGroupIdentifier: appGroup)?
            .appendingPathComponent(fileName, isDirectory: false)
    }

    static func read() -> WidgetInfo? {
        guard let url = fileURL, let data = try? Data(contentsOf: url) else { return nil }
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .millisecondsSince1970
        return try? decoder.decode(WidgetInfo.self, from: data)
    }

    @discardableResult
    static func write(_ info: WidgetInfo) -> Bool {
        guard let url = fileURL else { return false }
        let encoder = JSONEncoder()
        encoder.dateEncodingStrategy = .millisecondsSince1970
        guard let data = try? encoder.encode(info) else { return false }
        do {
            try data.write(to: url, options: .atomic)
            return true
        } catch {
            return false
        }
    }
}
