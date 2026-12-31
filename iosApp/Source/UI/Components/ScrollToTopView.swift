//
//  ScrollToTopView.swift
//  FeedFlow
//
//  Created by Marco Gomiero on 10/08/25.
//  Copyright © 2025 FeedFlow. All rights reserved.
//
import SwiftUI

struct ScrollToTopView: View {
    let onScrollToTop: () -> Void
    let isVisible: Bool

    var body: some View {
        if isVisible {
            if #available(iOS 26.0, *) {
                Button(action: onScrollToTop) {
                    icon
                        .frame(width: 50, height: 44)
                        .background(Color(.secondarySystemGroupedBackground), in: Capsule())
                        .contentShape(Capsule())
                }
                .buttonStyle(.plain)
                .shadow(color: .black.opacity(0.15), radius: 3, y: 1)
                .frame(width: 74)
            } else {
                Button(action: onScrollToTop) {
                    icon
                }
                .frame(width: 50, height: 50)
                .background(.regularMaterial)
                .clipShape(Circle())
                .shadow(radius: 5)
            }
        }
    }

    private var icon: some View {
        Label(
            feedFlowStrings.scrollToTopButtonContentDescription,
            systemImage: "arrow.up.circle.fill"
        )
        .foregroundStyle(.primary)
        .labelStyle(.iconOnly)
        .fontWeight(.medium)
        .imageScale(.large)
    }
}

private struct ShowsScrollToTopViewModifier: ViewModifier {
    let onScrollToTop: () -> Void
    @State private var showButton = false

    func body(content: Content) -> some View {
        ZStack {
            content

            HStack {
                Spacer()
                VStack {
                    Spacer()
                    ScrollToTopView(onScrollToTop: onScrollToTop, isVisible: showButton)
                        .padding()
                        .transition(.scale.combined(with: .opacity))
                }
            }
        }
    }
}

extension View {
    /// A function that returns a view after it applies `ShowsScrollToTopViewModifier` to it.
    func showsScrollToTop(onScrollToTop: @escaping () -> Void) -> some View {
        modifier(ShowsScrollToTopViewModifier(onScrollToTop: onScrollToTop))
    }

    /// A function that returns a view after it applies `ShowsScrollToTopViewModifier` with custom visibility control.
    func showsScrollToTop(isVisible: Bool, onScrollToTop: @escaping () -> Void) -> some View {
        modifier(ShowsScrollToTopViewModifierWithBinding(isVisible: isVisible, onScrollToTop: onScrollToTop))
    }
}

private struct ShowsScrollToTopViewModifierWithBinding: ViewModifier {
    let isVisible: Bool
    let onScrollToTop: () -> Void

    func body(content: Content) -> some View {
        ZStack {
            content

            HStack {
                Spacer()
                VStack {
                    Spacer()
                    ScrollToTopView(onScrollToTop: onScrollToTop, isVisible: isVisible)
                        .padding()
                        .transition(.scale.combined(with: .opacity))
                }
            }
        }
    }
}
