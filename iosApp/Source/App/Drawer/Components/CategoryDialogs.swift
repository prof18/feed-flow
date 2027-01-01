import FeedFlowKit
import SwiftUI

struct DeleteCategoryDialog: View {
    @Binding var isPresented: Bool
    @Binding var categoryToDelete: FeedSourceCategory?
    let onDelete: (String) -> Void

    var body: some View {
        EmptyView()
            .alert(
                feedFlowStrings.deleteNamedTitle(categoryToDelete?.title ?? ""),
                isPresented: $isPresented
            ) {
                Button(feedFlowStrings.cancelButton, role: .cancel) {
                    categoryToDelete = nil
                }
                Button(feedFlowStrings.deleteFeed, role: .destructive) {
                    if let category = categoryToDelete {
                        onDelete(category.id)
                    }
                    categoryToDelete = nil
                }
            } message: {
                Text(feedFlowStrings.deleteCategoryConfirmationMessage)
            }
    }
}

struct EditCategoryDialog: View {
    @Environment(AppState.self)
    private var appState

    @Binding var categoryToEdit: EditCategoryRequest?
    @Binding var editedCategoryName: String
    let validateCategoryName: (String, CategoryName) -> CategoryNameValidationResult
    let onSave: (String, String) -> Void

    var body: some View {
        EmptyView()
            .sheet(
                item: $categoryToEdit,
                onDismiss: {
                    editedCategoryName = ""
                },
                content: { request in
                    EditCategoryNameSheet(
                        categoryId: request.id,
                        categoryName: $editedCategoryName,
                        validateCategoryName: validateCategoryName,
                        onSave: { newName in
                            onSave(request.id, newName)
                            categoryToEdit = nil
                        }
                    )
                    .snackbarPresentationSurface(in: appState)
                }
            )
    }
}

private struct EditCategoryNameSheet: View {
    @Environment(\.dismiss)
    private var dismiss

    let categoryId: String
    @Binding var categoryName: String
    let validateCategoryName: (String, CategoryName) -> CategoryNameValidationResult
    let onSave: (String) -> Void

    @FocusState private var isTextFieldFocused: Bool

    private var validationResult: CategoryNameValidationResult {
        validateCategoryName(categoryId, CategoryName(name: categoryName))
    }

    private var hasDuplicateName: Bool {
        validationResult == .duplicate
    }

    private var canSave: Bool {
        validationResult == .valid
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: Spacing.regular) {
                TextField(feedFlowStrings.categoryName, text: $categoryName)
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.words)
                    .padding()
                    .background(Color(UIColor.secondarySystemBackground))
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                    .focused($isTextFieldFocused)
                    .accessibilityIdentifier(CategoryDialogAccessibilityIdentifiers.renameCategoryInput)

                if hasDuplicateName {
                    Text(feedFlowStrings.categoryNameAlreadyExists)
                        .font(.footnote)
                        .foregroundStyle(.red)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }

                Button(feedFlowStrings.actionSave) {
                    onSave(categoryName)
                }
                .buttonStyle(.borderedProminent)
                .disabled(!canSave)
                .accessibilityIdentifier(CategoryDialogAccessibilityIdentifiers.renameCategorySaveButton)
            }
            .padding()
            .navigationTitle(feedFlowStrings.editCategory)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(feedFlowStrings.cancelButton, role: .cancel) {
                        dismiss()
                    }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .onAppear {
            DispatchQueue.main.async {
                isTextFieldFocused = true
            }
        }
    }
}
