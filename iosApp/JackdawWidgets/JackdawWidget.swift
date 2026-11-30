import SwiftUI
import WidgetKit

struct JackdawEntry: TimelineEntry, Sendable {
    enum Content: Equatable, Sendable {
        case unavailable
        case noPacks
        case progress(WidgetInfo.Counts, goal: Int)

        static let sample = Content.progress(WidgetInfo.Counts(dueCount: 12, streak: 5, reviewsToday: 8), goal: 20)
    }

    let date: Date
    let content: Content
}

struct JackdawProvider: TimelineProvider {
    func placeholder(in context: Context) -> JackdawEntry {
        JackdawEntry(date: Date(), content: .sample)
    }

    func getSnapshot(in context: Context, completion: @escaping @Sendable (JackdawEntry) -> Void) {
        let now = Date()
        if context.isPreview {
            completion(JackdawEntry(date: now, content: .sample))
        } else {
            completion(Self.entries(from: now, info: WidgetShelf.read())[0])
        }
    }

    func getTimeline(in context: Context, completion: @escaping @Sendable (Timeline<JackdawEntry>) -> Void) {
        completion(Timeline(entries: Self.entries(from: Date(), info: WidgetShelf.read()), policy: .never))
    }

    static func entries(from now: Date, info: WidgetInfo?) -> [JackdawEntry] {
        guard let info, now < info.forecastUntil else { return [JackdawEntry(date: now, content: .unavailable)] }
        let expired = JackdawEntry(date: info.forecastUntil, content: .unavailable)
        guard info.packCount > 0 else { return [JackdawEntry(date: now, content: .noPacks), expired] }
        let known = info.timeline(from: now).map { change in
            JackdawEntry(date: change.at, content: .progress(change.counts, goal: info.dailyGoal))
        }
        return known + [expired]
    }
}

@main
struct JackdawWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: WidgetShelf.kind, provider: JackdawProvider()) { entry in
            JackdawWidgetView(entry: entry)
        }
        .configurationDisplayName(L10n.tr("widget.name"))
        .description(L10n.tr("widget.description"))
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryCircular, .accessoryRectangular, .accessoryInline])
    }
}

struct JackdawWidgetView: View {
    @Environment(\.widgetFamily) private var family
    let entry: JackdawEntry

    var body: some View {
        content
            .containerBackground(for: .widget) {
                background
            }
    }

    @ViewBuilder
    private var content: some View {
        switch family {
        case .accessoryCircular:
            CircularView(content: entry.content)
        case .accessoryRectangular:
            RectangularView(content: entry.content)
        case .accessoryInline:
            InlineView(content: entry.content)
        case .systemMedium:
            HomeView(content: entry.content, wide: true)
        default:
            HomeView(content: entry.content, wide: false)
        }
    }

    @ViewBuilder
    private var background: some View {
        switch family {
        case .accessoryCircular, .accessoryRectangular, .accessoryInline:
            Color.clear
        default:
            Brand.surface
        }
    }
}

private struct Numbers {
    let counts: WidgetInfo.Counts
    let goal: Int

    var caughtUp: Bool { counts.dueCount == 0 }
    var goalReached: Bool { counts.reviewsToday >= goal }
    var goalFraction: Double { goal > 0 ? min(1, Double(counts.reviewsToday) / Double(goal)) : 1 }
    var dueText: String { counts.dueCount > 999 ? "999+" : "\(counts.dueCount)" }

    var dueLabel: String {
        caughtUp ? L10n.tr("widget.caughtUp") : L10n.plural("widget.due.long", counts.dueCount)
    }

    var dueLine: String {
        caughtUp ? L10n.tr("widget.caughtUp") : L10n.plural("widget.due.count", counts.dueCount)
    }

    var shortGoal: String {
        goalReached ? L10n.tr("widget.goal.done") : L10n.format("widget.goal.short", counts.reviewsToday, goal)
    }

    var longGoal: String {
        goalReached ? L10n.tr("widget.goal.reached") : L10n.format("widget.goal.long", counts.reviewsToday, goal)
    }
}

private struct HomeView: View {
    let content: JackdawEntry.Content
    let wide: Bool

    var body: some View {
        switch content {
        case .unavailable:
            MessageView(title: L10n.tr("widget.name"), detail: L10n.tr("widget.unavailable"))
        case .noPacks:
            MessageView(title: L10n.tr("widget.noPacks"), detail: L10n.tr("widget.noPacks.hint"))
        case let .progress(counts, goal):
            if wide {
                WideView(progress: Numbers(counts: counts, goal: goal))
            } else {
                SmallView(progress: Numbers(counts: counts, goal: goal))
            }
        }
    }
}

private struct MessageView: View {
    let title: String
    let detail: String

    var body: some View {
        VStack(spacing: 6) {
            Image(systemName: "books.vertical.fill")
                .font(.title2)
                .foregroundStyle(Brand.accent)
                .widgetAccentable()
            Text(title)
                .font(.brand(.subheadline, weight: .semibold))
                .foregroundStyle(Brand.text)
                .multilineTextAlignment(.center)
            Text(detail)
                .font(.brand(.caption))
                .foregroundStyle(Brand.textSecondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

private struct SmallView: View {
    let progress: Numbers

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            StreakLabel(streak: progress.counts.streak, long: false)
            Spacer(minLength: 4)
            DueNumber(progress: progress, size: 44)
            Text(progress.caughtUp ? L10n.tr("widget.caughtUp") : L10n.tr("widget.due"))
                .font(.brand(.subheadline))
                .foregroundStyle(Brand.textSecondary)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
            Spacer(minLength: 4)
            GoalBar(progress: progress, text: progress.shortGoal)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
    }
}

private struct WideView: View {
    let progress: Numbers

    var body: some View {
        HStack(spacing: 16) {
            VStack(alignment: .leading, spacing: 2) {
                DueNumber(progress: progress, size: 52)
                Text(progress.dueLabel)
                    .font(.brand(.subheadline))
                    .foregroundStyle(Brand.textSecondary)
                    .lineLimit(2)
                    .minimumScaleFactor(0.8)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            VStack(alignment: .leading, spacing: 12) {
                StreakLabel(streak: progress.counts.streak, long: true)
                GoalBar(progress: progress, text: progress.longGoal)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

private struct DueNumber: View {
    let progress: Numbers
    let size: CGFloat

    var body: some View {
        if progress.caughtUp {
            Image(systemName: "checkmark.circle.fill")
                .font(.system(size: size * 0.8, weight: .semibold))
                .foregroundStyle(Brand.success)
                .widgetAccentable()
        } else {
            Text(progress.dueText)
                .font(.system(size: size, weight: .bold, design: .rounded))
                .foregroundStyle(Brand.accent)
                .lineLimit(1)
                .minimumScaleFactor(0.5)
                .contentTransition(.numericText())
                .widgetAccentable()
        }
    }
}

private struct StreakLabel: View {
    let streak: Int
    let long: Bool

    var body: some View {
        HStack(spacing: 4) {
            Image(systemName: "flame.fill")
                .foregroundStyle(Brand.flame)
            Text(long ? L10n.plural("widget.streak", streak) : "\(streak)")
                .foregroundStyle(Brand.text)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
        }
        .font(.brand(.subheadline, weight: .semibold))
    }
}

private struct GoalBar: View {
    let progress: Numbers
    let text: String

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            ProgressView(value: progress.goalFraction)
                .tint(progress.goalReached ? Brand.success : Brand.accent)
            Text(text)
                .font(.brand(.caption))
                .foregroundStyle(Brand.textSecondary)
                .lineLimit(2)
                .minimumScaleFactor(0.8)
        }
    }
}

private struct CircularView: View {
    let content: JackdawEntry.Content

    var body: some View {
        switch content {
        case .unavailable, .noPacks:
            ZStack {
                AccessoryWidgetBackground()
                Image(systemName: "books.vertical.fill")
                    .font(.title3)
            }
        case let .progress(counts, goal):
            let progress = Numbers(counts: counts, goal: goal)
            Gauge(value: progress.goalFraction) {
                Image(systemName: "flame.fill")
            } currentValueLabel: {
                if progress.caughtUp {
                    Image(systemName: "checkmark")
                } else {
                    Text(progress.dueText)
                }
            }
            .gaugeStyle(.accessoryCircularCapacity)
            .widgetAccentable()
        }
    }
}

private struct RectangularView: View {
    let content: JackdawEntry.Content

    var body: some View {
        VStack(alignment: .leading, spacing: 1) {
            Text(L10n.tr("widget.name"))
                .font(.headline)
                .widgetAccentable()
            switch content {
            case .unavailable:
                Text(L10n.tr("widget.unavailable"))
            case .noPacks:
                Text(L10n.tr("widget.noPacks"))
            case let .progress(counts, goal):
                let progress = Numbers(counts: counts, goal: goal)
                Text(progress.dueLine)
                Label(progress.shortGoal, systemImage: "flame.fill")
                    .labelStyle(StreakLabelStyle(streak: counts.streak))
            }
        }
        .lineLimit(1)
        .minimumScaleFactor(0.8)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

private struct StreakLabelStyle: LabelStyle {
    let streak: Int

    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 3) {
            configuration.icon
            Text(verbatim: "\(streak)")
            Text(verbatim: "·")
            configuration.title
        }
    }
}

private struct InlineView: View {
    let content: JackdawEntry.Content

    var body: some View {
        switch content {
        case .unavailable:
            Text(L10n.tr("widget.unavailable"))
        case .noPacks:
            Text(L10n.tr("widget.noPacks"))
        case let .progress(counts, goal):
            let progress = Numbers(counts: counts, goal: goal)
            Label(L10n.format("widget.inline", counts.streak, progress.dueLine), systemImage: "flame.fill")
        }
    }
}
