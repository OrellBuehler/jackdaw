import SwiftUI

struct CramCard: View {
    let request: StudyRequest
    let style: PackStyle
    @Environment(AppModel.self) private var model
    @State private var store: CramStore
    @State private var confirmRestart = false
    @State private var confirmEnd = false
    @State private var showsExamSheet = false

    init(scope: CramScope, request: StudyRequest, style: PackStyle) {
        self.request = request
        self.style = style
        _store = State(initialValue: CramStore(scope: scope))
    }

    var body: some View {
        content
            .task {
                await store.watch()
            }
    }

    @ViewBuilder
    private var content: some View {
        if let info = store.info {
            if info.total > 0 {
                if info.active {
                    activeCard(info)
                } else {
                    idleCard
                }
            }
        } else {
            idleCard
        }
    }

    private var idleCard: some View {
        Button {
            model.beginStudy(request)
        } label: {
            HStack(spacing: 14) {
                icon("bolt.fill")
                VStack(alignment: .leading, spacing: 2) {
                    Text("cram.title")
                        .font(.brand(.subheadline, weight: .bold))
                        .foregroundStyle(Brand.text)
                    Text("cram.subtitle")
                        .font(.brand(.caption))
                        .foregroundStyle(Brand.textSecondary)
                        .multilineTextAlignment(.leading)
                }
                Spacer(minLength: 0)
                Image(systemName: "play.circle.fill")
                    .font(.system(size: 24))
                    .foregroundStyle(style.accentText)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
            .card(radius: 22)
        }
        .buttonStyle(PressableStyle())
    }

    private func activeCard(_ info: CramInfo) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 14) {
                icon(info.isComplete ? "checkmark.seal.fill" : "bolt.fill")
                VStack(alignment: .leading, spacing: 2) {
                    Text(L10n.tr(info.isComplete ? "cram.finished.complete.title" : "cram.title"))
                        .font(.brand(.subheadline, weight: .bold))
                        .foregroundStyle(Brand.text)
                    Text(L10n.format("cram.progress", info.done, info.total))
                        .font(.brand(.caption))
                        .foregroundStyle(Brand.textSecondary)
                        .monospacedDigit()
                }
                Spacer(minLength: 0)
                menu(info)
            }
            ProgressBar(value: info.progress, tint: style.accentText, track: style.base.opacity(0.18), height: 8)
            if let line = examLine(info) {
                Text(line)
                    .font(.brand(.footnote, weight: .semibold))
                    .foregroundStyle(Brand.textSecondary)
            }
            Button {
                if info.isComplete {
                    startAgain()
                } else {
                    model.beginStudy(request)
                }
            } label: {
                Label(L10n.tr(info.isComplete ? "cram.again" : "cram.next"), systemImage: "play.fill")
            }
            .buttonStyle(BrandButtonStyle(fill: style.base, foreground: style.onBase))
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .card(radius: 22)
        .confirmationDialog("cram.restart.title", isPresented: $confirmRestart, titleVisibility: .visible) {
            Button("cram.restart.confirm", role: .destructive) {
                Task { await store.restart() }
            }
            Button("common.cancel", role: .cancel) {}
        } message: {
            Text("cram.restart.message")
        }
        .confirmationDialog("cram.end.title", isPresented: $confirmEnd, titleVisibility: .visible) {
            Button("cram.end.confirm", role: .destructive) {
                Task { await store.end() }
            }
            Button("common.cancel", role: .cancel) {}
        } message: {
            Text("cram.end.message")
        }
        .sheet(isPresented: $showsExamSheet) {
            ExamDateSheet(initial: info.examDate) { date in
                Task { await store.setExamDate(date) }
            }
        }
    }

    private func icon(_ name: String) -> some View {
        Image(systemName: name)
            .font(.system(size: 18, weight: .semibold))
            .foregroundStyle(style.accentText)
            .frame(width: 40, height: 40)
            .background(style.base.opacity(0.14), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private func menu(_ info: CramInfo) -> some View {
        Menu {
            Button {
                showsExamSheet = true
            } label: {
                Label(L10n.tr(info.examDate == nil ? "cram.exam.set" : "cram.exam.change"), systemImage: "calendar")
            }
            Button {
                confirmRestart = true
            } label: {
                Label("cram.restart", systemImage: "arrow.counterclockwise")
            }
            Button(role: .destructive) {
                confirmEnd = true
            } label: {
                Label("cram.end", systemImage: "xmark.circle")
            }
        } label: {
            Image(systemName: "ellipsis.circle")
                .font(.system(size: 22))
                .foregroundStyle(style.accentText)
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .accessibilityLabel("cram.menu")
    }

    private func startAgain() {
        Task {
            await store.restart()
            model.beginStudy(request)
        }
    }

    private func examLine(_ info: CramInfo) -> String? {
        guard let exam = info.examDate else { return nil }
        guard info.daysLeft != nil else { return L10n.tr("cram.exam.past") }
        let calendar = Calendar.current
        let today = calendar.startOfDay(for: Date())
        let days = calendar.dateComponents([.day], from: today, to: calendar.startOfDay(for: exam)).day ?? 0
        var parts: [String]
        if days <= 0 {
            parts = [L10n.tr("cram.exam.today")]
        } else if days == 1 {
            parts = [L10n.tr("cram.exam.tomorrow")]
        } else {
            parts = [L10n.format("cram.exam.in", days)]
        }
        if !info.isComplete, let quota = info.quotaToday {
            let remaining = max(0, quota - info.doneToday)
            parts.append(remaining > 0 ? L10n.format("cram.exam.togo", remaining) : L10n.tr("cram.exam.quotareached"))
        }
        return parts.joined(separator: " · ")
    }
}

private struct ExamDateSheet: View {
    let initial: Date?
    let onSave: (Date?) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var date: Date

    private var today: Date { Calendar.current.startOfDay(for: Date()) }

    init(initial: Date?, onSave: @escaping (Date?) -> Void) {
        self.initial = initial
        self.onSave = onSave
        _date = State(initialValue: max(initial ?? Date(), Calendar.current.startOfDay(for: Date())))
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    Text("cram.exam.message")
                        .font(.brand(.subheadline))
                        .foregroundStyle(Brand.textSecondary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    DatePicker(
                        "cram.exam.title",
                        selection: $date,
                        in: today...,
                        displayedComponents: .date
                    )
                    .datePickerStyle(.graphical)
                    .labelsHidden()
                    .padding(8)
                    .card(radius: 22)
                    if initial != nil {
                        Button {
                            onSave(nil)
                            dismiss()
                        } label: {
                            Text("cram.exam.remove")
                        }
                        .buttonStyle(SoftButtonStyle(tint: Brand.error))
                    }
                }
                .padding(16)
            }
            .background(Brand.background.ignoresSafeArea())
            .navigationTitle("cram.exam.title")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("common.cancel") {
                        dismiss()
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("common.save") {
                        onSave(date)
                        dismiss()
                    }
                }
            }
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
    }
}
