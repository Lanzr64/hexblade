# hexblade

适用于 Minecraft 1.20.1 Forge 的 Hex Casting 扩展。客户端和服务端均需安装，可独立于 Hex Ranthought 使用。

在咒法学手册的「图案 → 卓越法术 → 媒质炼成」查看三把刀和生物的炼成配方。进入「图案 → 咒术利刃」查看灌注、刀技、刃悟和分身。按 R 切换石英之刃的收刀和拔刀状态。

石英之刃使用原版攻击，不继承 Better Combat 的 katana 动作或双手武器规则。武器属性文件保留空属性以阻止 Better Combat 按内部物品 ID 自动匹配动作，避免副手施法时被当作空物品。

空间之思、空间居合、斩切、圆月斩、矢量瞬身、分身、分身归一和噬刃只能由咒术利刃施放。通过其他途径施放会触发「利刃脱手」并中止咒术，主手和副手各自掉落整组物品，空手跳过。使用咒术利刃但灌注槽位不符时不会掉落。刃意解放、刃意归寂、刃意之思、刃意内视和灌注图案仍可用法杖施放。

## 从 Hex Ranthought 迁移

先备份世界，在首次打开世界前将 Hex Ranthought 更新至 1.20.1-0.2.25 或更高版本，并安装 hexblade。请勿与仍包含利刃的旧版一起使用。三把刀的旧物品 ID 由 Forge 重映射，刃悟进度和刃意数据沿用原存档键，媒质炼成和空间居合保留世界笔画。自定义配方需将炼成类型和利刃 ID 的命名空间改为 `hexblade`。有自定义刃意参数时，请在升级前将 config/hex_ranthought-common.toml 的 [bladeIntent] 段复制到 config/hexblade-common.toml。

## 构建

运行游戏时需要同时安装 Hex Casting 0.11.2、0.11.3 或 0.11.4 及其 Forge 前置。工程构建依赖和 JDK 缓存放在 `D:\ENV`：

```powershell
$env:GRADLE_USER_HOME='D:\ENV\gradle-cache'
$env:JAVA_HOME='D:\ENV\jdk\jdk-17.0.20.1+1'
.\gradlew.bat build
```

产物位于 build/libs/。模型预览工具见 [刃意化身预览](tools/intent-preview/README.md)。授权条款见 [LICENSE.txt](LICENSE.txt)。
