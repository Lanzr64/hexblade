# 刃意化身预览

选择「解放」查看晶核聚光、化身上冲和碎晶迸射。切到「第一人称」可对照准星位置。打开 `index.html#burst` 可直接定位到解放动作，`burst.png` 和 `burst-eye.png` 分别展示第 6 刻的正面和第一人称效果。

在仓库根目录的 PowerShell 中运行 `./tools/intent-preview/preview.ps1`。打开生成的 `build/intent-model/index.html`，可旋转、缩放、切换视角和慢放动作。切换至「第一人称」后，选择横斩、拔刀、收刀或放印，拖动进度条检查刀光与中央准星的相对位置。切换至「俯视」可检查挥砍时小臂、刀柄和刀身的方向。拔刀进度 0% 至 30% 展示刀镡离开鞘口到刀尖出鞘的过程，收刀进度 70% 至 100% 沿原路归鞘。选择「放印」检查左手从左腰向右上方抬刀、鞘身位于小臂下方的过程。预览目录还会生成各动作的 PNG，包括放印的正面、侧面和背面。

使用 `./tools/intent-preview/preview.ps1 -Watch -Output ../BladeIntent-Shots/Studio` 时，保存 IntentAvatar.java、IntentBurst.java、IntentMesh.java、IntentClient.java 或预览工具后会自动重新导出。刷新浏览器查看新版本，按 Ctrl+C 退出监听。

脚本使用 Java 17 和本地开发依赖。首次缺少开发类路径时会调用 Gradle 的 classes 和 prepareRunClient，不启动游戏。后续只单独编译模型和预览代码。修改其他依赖类后请先运行 `./gradlew.bat classes`。

预览复用游戏的模型顶点，使用固定青色和独立相机。每刻采样三次，按三分之一速度回放。它适合核对轮廓、关节、拖尾与泪痕，第一人称预览使用约 70° 的垂直视场角，复用游戏刀光的几何和动画进度，不模拟持刀手、玩家遮挡、光影或网络同步。
