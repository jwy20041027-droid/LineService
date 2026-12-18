import SwiftUI
import UIKit

struct RootView: View {
    @EnvironmentObject private var viewModel: AppViewModel

    var body: some View {
        TabView(selection: $viewModel.selectedTab) {
            NavigationStack {
                ParseView()
            }
            .tabItem {
                Label("解析", systemImage: "link")
            }
            .tag(0)

            NavigationStack {
                HistoryView()
            }
            .tabItem {
                Label("历史", systemImage: "clock.arrow.circlepath")
            }
            .tag(1)

            NavigationStack {
                SettingsView()
            }
            .tabItem {
                Label("设置", systemImage: "gearshape")
            }
            .tag(2)
        }
        .tint(.accentColor)
        .preferredColorScheme(viewModel.settings.themeMode.colorScheme)
        .alert("需要相册权限", isPresented: $viewModel.showPermissionAlert) {
            Button("去系统设置") {
                openSystemSettings()
            }
            Button("取消", role: .cancel) {}
        } message: {
            Text("没有相册写入权限，图片和视频无法保存。请在系统设置中允许“链接收藏家”添加照片后重试。")
        }
    }

    private func openSystemSettings() {
        guard let url = URL(string: UIApplication.openSettingsURLString) else { return }
        UIApplication.shared.open(url)
    }
}
