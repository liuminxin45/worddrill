# 速刷单词 · 专升本

基于 [SpeakerC/worddrill](https://github.com/SpeakerC/worddrill/tree/d43387cb7b6c00657b4f687e25afcf670e461b86) 的 Android 分支。修改于 2027-01-01。应用代码遵循 [GPL-3.0](LICENSE)，保留[第三方许可](THIRD-PARTY-NOTICES.md)。

- **闪卡快刷**：点卡片翻面，左滑忘了、右滑记得。可撤销上一次判断。
- **英译汉**：答对约 150 毫秒后切题；答错或不认识先看答案，本轮总词数不变，结束后可单独再练错词。
- 每轮 100、300、1000 或全部，优先未练词。长单词按实际可用宽度缩放，极长文本可横向滚动。
- 进入新题时自动播放预录人声，点英文重听。没有音色、速度或开关设置；未匹配时不合成、不联网。录音调整音量、裁剪首尾静音并对部分录音降噪，转码为 Ogg Opus。各段录音独立授权，作者、许可及原始文件地址见[录音署名](app/src/main/assets/credits.txt)。按 recordings.tsv 的文件名、字节起点和长度可取出单条 .ogg。
- 默认[四川专升本 · 大学英语](SICHUAN.md)。考纲词头展开为 3640 条，每一条有离线人声；拼写变体和同音词可共用同一个录音。各位录音者口音不同，参考音标不一定与录音完全相同。其他词库、导入词表按词头匹配已有录音。设置 → 词库可切换或导入自己的 UTF-8 TXT。每行如 `measure | n. | 措施`，只写需要的考义。英译汉至少需四个不同中文释义。
- 设置中可导出或合并学习备份。此试用版与首版独立安装，不会覆盖其学习数据。

### GitHub Actions 构建

1. 在自己的 fork 里启用 Actions。推送代码到 main，或在 Actions → CI → Run workflow 选择 main 手动运行。
2. CI 使用 JDK 21、Android SDK 36，执行单元测试、构建并核验 Debug APK。成功后在本次运行底部的 Artifacts 下载 WordDrill-v2-debug-apk，解压得到 app-debug.apk。无需本地 Android SDK。
3. 独立包名 `io.github.liuminxin45.worddrill.study`，不覆盖原版，也不继承它的数据；已停用原版主应用更新。Debug APK 仅适合试用，不同构建的临时签名可能不同，覆盖安装前请先导出学习数据。

### 可选：长期安装

Release 工作流在手动触发或推送 v 开头的标签时执行。它不创建公开 Release。未配置签名时只生成临时签名的 preview APK，不适合长期覆盖升级。要保留跨版本更新能力，应使用自己的固定签名，不用上游仓库公开的调试密钥。在自己的仓库 Settings → Secrets and variables → Actions 配置：

- WORDDRILL_KEYSTORE_B64：自有签名库的 Base64 内容。
- WORDDRILL_STORE_PASSWORD 和 WORDDRILL_KEY_ALIAS：签名库密码与别名。
- WORDDRILL_KEY_PASSWORD：可选，不填则使用签名库密码。

仅从已信任的代码运行带签名的工作流。密钥请另行安全备份，切勿提交到 Git 或放在公开日志中。
