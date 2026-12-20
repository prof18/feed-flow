//
//  ImportExportScreen.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 01/09/23.
//  Copyright © 2023 FeedFlow. All rights reserved.
//

import FeedFlowKit
import SwiftUI
import UniformTypeIdentifiers

struct ImportExportScreen: View {
    @Environment(\.dismiss)
    private var dismiss

    @StateObject private var vmStoreOwner = VMStoreOwner<ImportExportViewModel>(Deps.shared.getImportExportViewModel())

    @State private var feedImportExportState: FeedImportExportState = .Idle()
    @State private var sheetToShow: ImportExportSheetToShow?
    @State private var showFileExporter = false
    @State private var exportDocument: ExportDocument?
    @State private var exportContentType: UTType = .xml
    @State private var exportOperation: ImportExportOperation = .exportFeeds
    @State private var isAwaitingSave = false
    @State private var exportDefaultFileName = ""
    @State private var articleExportFilter: ArticleExportFilter = .all

    var showCloseButton = false
    let fetchFeeds: () -> Void

    var body: some View {
        NavigationStack {
            ImportExportContent(
                feedImportExportState: displayedState,
                articleExportFilter: $articleExportFilter,
                onImportClick: {
                    sheetToShow = .opmlFilePicker
                },
                onExportClick: exportFeeds,
                onImportArticlesClick: {
                    sheetToShow = .csvFilePicker
                },
                onExportArticlesClick: exportArticles,
                onRetryClick: retryFailedOperation,
                onChooseAnotherFileClick: {
                    vmStoreOwner.instance.clearState()
                    sheetToShow = .opmlFilePicker
                },
                onDoneClick: {
                    fetchFeeds()
                    vmStoreOwner.instance.clearState()
                }
            )
            .navigationTitle(feedFlowStrings.importExportOpmlTitle)
            .navigationBarTitleDisplayMode(.inline)
            .background(Color.secondaryBackgroundColor)
            .toolbar {
                if showCloseButton {
                    ToolbarItem(placement: .navigationBarLeading) {
                        Button {
                            dismiss()
                        } label: {
                            if isiOS26OrLater() {
                                Image(systemName: "xmark")
                            } else {
                                Image(systemName: "xmark.circle")
                            }
                        }
                        .accessibilityLabel(feedFlowStrings.closeButtonContentDescription)
                    }
                }
            }
            .task {
                for await state in vmStoreOwner.instance.importExportState {
                    self.feedImportExportState = state
                    if state is FeedImportExportState.ExportSuccess {
                        isAwaitingSave = true
                        prepareExport(
                            url: getUrlForOpmlExport(),
                            contentType: .xml,
                            defaultFileName: getDefaultOpmlFilename(),
                            operation: .exportFeeds
                        )
                    } else if state is FeedImportExportState.ArticleExportSuccess {
                        isAwaitingSave = true
                        prepareExport(
                            url: getUrlForArticlesExport(filter: articleExportFilter),
                            contentType: .commaSeparatedText,
                            defaultFileName: getDefaultArticlesFilename(filter: articleExportFilter),
                            operation: .exportArticles
                        )
                    }
                }
            }
            .sheet(item: $sheetToShow) { item in
                switch item {
                case .opmlFilePicker:
                    FilePickerController(
                        supportedTypes: opmlImportContentTypes,
                        initialDirectoryURL: e2eImportDirectoryURL
                    ) { url in
                        Task {
                            do {
                                let data = try await readFileData(from: url)
                                vmStoreOwner.instance.importFeed(opmlInput: OpmlInput(opmlData: data))
                            } catch {
                                reportFileLoadError(operation: .importFeeds)
                            }
                        }
                    }
                case .csvFilePicker:
                    FilePickerController(
                        supportedTypes: [.commaSeparatedText],
                        initialDirectoryURL: e2eImportDirectoryURL
                    ) { url in
                        Task {
                            do {
                                let data = try await readFileData(from: url)
                                vmStoreOwner.instance.importArticles(csvInput: CsvInput(csvData: data))
                            } catch {
                                reportFileLoadError(operation: .importArticles)
                            }
                        }
                    }
                }
            }
            .fileExporter(
                isPresented: $showFileExporter,
                document: exportDocument,
                contentTypes: [exportContentType],
                defaultFilename: exportDefaultFileName,
                onCompletion: { result in
                    isAwaitingSave = false
                    if case .failure = result {
                        vmStoreOwner.instance.reportError(operation: exportOperation)
                    }
                },
                onCancellation: {
                    isAwaitingSave = false
                    vmStoreOwner.instance.clearState()
                }
            )
        }
    }

    /// While the save dialog is open, the export is not done yet: keep showing its progress.
    private var displayedState: FeedImportExportState {
        guard isAwaitingSave else { return feedImportExportState }
        if feedImportExportState is FeedImportExportState.ExportSuccess {
            return FeedImportExportState.LoadingExport(contentType: .feedsOpml)
        }
        if feedImportExportState is FeedImportExportState.ArticleExportSuccess {
            return FeedImportExportState.LoadingExport(contentType: .articlesCsv)
        }
        return feedImportExportState
    }

    private func exportFeeds() {
        vmStoreOwner.instance.startExport(contentType: .feedsOpml)
        if let url = getUrlForOpmlExport() {
            vmStoreOwner.instance.exportFeed(opmlOutput: OpmlOutput(url: url))
        } else {
            vmStoreOwner.instance.reportError(operation: .exportFeeds)
        }
    }

    private func exportArticles(filter: ArticleExportFilter) {
        vmStoreOwner.instance.startExport(contentType: .articlesCsv)
        if let url = getUrlForArticlesExport(filter: filter) {
            vmStoreOwner.instance.exportArticles(
                csvOutput: CsvOutput(url: url),
                filter: filter
            )
        } else {
            vmStoreOwner.instance.reportError(operation: .exportArticles)
        }
    }

    private func retryFailedOperation() {
        guard let error = feedImportExportState as? FeedImportExportState.Error else { return }
        vmStoreOwner.instance.clearState()
        switch error.operation {
        case .importFeeds:
            sheetToShow = .opmlFilePicker
        case .exportFeeds:
            exportFeeds()
        case .importArticles:
            sheetToShow = .csvFilePicker
        case .exportArticles:
            exportArticles(filter: articleExportFilter)
        }
    }

    private func getUrlForOpmlExport() -> URL? {
        let cacheDirectory = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first

        let formattedDate = vmStoreOwner.instance.getCurrentDateForExport()
        let deviceName = UIDevice.current.name.replacingOccurrences(of: " ", with: "-")
        let fileName = "feedflow-export_\(formattedDate)_\(deviceName).opml".lowercased()

        return cacheDirectory?.appendingPathComponent(fileName)
    }

    private func getDefaultOpmlFilename() -> String {
        let formattedDate = vmStoreOwner.instance.getCurrentDateForExport()
        let deviceName = UIDevice.current.name.replacingOccurrences(of: " ", with: "-")
        return "feedflow-export_\(formattedDate)_\(deviceName).opml".lowercased()
    }

    private func getUrlForArticlesExport(filter: ArticleExportFilter) -> URL? {
        let cacheDirectory = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first

        let formattedDate = vmStoreOwner.instance.getCurrentDateForExport()
        let deviceName = UIDevice.current.name.replacingOccurrences(of: " ", with: "-")
        let fileName = "feedflow-articles-export_\(formattedDate)_\(deviceName)_\(articleExportFilterSuffix(filter)).csv"

        return cacheDirectory?.appendingPathComponent(fileName)
    }

    private func getDefaultArticlesFilename(filter: ArticleExportFilter) -> String {
        let formattedDate = vmStoreOwner.instance.getCurrentDateForExport()
        let deviceName = UIDevice.current.name.replacingOccurrences(of: " ", with: "-")
        return "feedflow-articles-export_\(formattedDate)_\(deviceName)_\(articleExportFilterSuffix(filter)).csv"
    }

    private func prepareExport(
        url: URL?,
        contentType: UTType,
        defaultFileName: String,
        operation: ImportExportOperation
    ) {
        exportOperation = operation
        guard let url else {
            isAwaitingSave = false
            vmStoreOwner.instance.reportError(operation: operation)
            return
        }
        Task {
            do {
                let data = try await readFileData(from: url)
                guard !Task.isCancelled else { return }
                exportDocument = ExportDocument(data: data)
                exportContentType = contentType
                exportDefaultFileName = defaultFileName
                showFileExporter = true
            } catch {
                isAwaitingSave = false
                vmStoreOwner.instance.reportError(operation: operation)
            }
        }
    }

    private func readFileData(from url: URL) async throws -> Data {
        try await Task.detached(priority: .userInitiated) {
            try Data(contentsOf: url)
        }.value
    }

    private func reportFileLoadError(operation: ImportExportOperation) {
        vmStoreOwner.instance.reportError(operation: operation)
    }

    private func articleExportFilterSuffix(_ filter: ArticleExportFilter) -> String {
        switch filter {
        case .all:
            return "all"
        case .read:
            return "read"
        case .unread:
            return "unread"
        case .bookmarked:
            return "bookmarked"
        }
    }

    private var opmlImportContentTypes: [UTType] {
        [.item]
    }

    private var e2eImportDirectoryURL: URL? {
        #if DEBUG
            FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first?
                .appendingPathComponent("e2e-import", isDirectory: true)
        #else
            nil
        #endif
    }
}
