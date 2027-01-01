# 速刷单词 · WordDrill Lite

基于 [SpeakerC/worddrill](https://github.com/SpeakerC/worddrill/tree/d43387cb7b6c00657b4f687e25afcf670e461b86) 的独立 Android 分支，面向大量英译汉快速复习。2027-01-01 调整速刷交互、英文发音和云端构建。遵循原项目 [GPL-3.0](LICENSE)，保留[第三方声明](THIRD-PARTY-NOTICES.md)。

### 直接开始

- 首页选择词库，每轮 100、300、1000 或全部。优先抽未练过的词；新词用完后进入随机复习。每日答题数包含错词重试，不等于去重词数。
- 看到英文，点中文。答对短暂显示正确项后自动前进；答错或点「不认识」则停留，点「下一题」继续，错词可再次练习。
- 题中点英文重听，右上角切换自动发音。设置可选英/美口音和 0.75×、1×、1.25×，试听请点 example。实际音色取决于手机语音引擎和英语语音数据；缺少语音时仍可刷词。其他训练、备份和语音包收在二级页。
- 在首页选择「导入 TXT」，选择 UTF-8 文本，核对预览并保存。每行一个英文词或词组，使用英文竖线分隔。需要专注某个考义就只填那个意思；按词头去重，避免同一词重复多行。建议至少 4 个不同释义，让四选一有足够选项。常规导入在本地完成，**不需要**智能解析。详见[数据说明](PRIVACY.md)。

```text
measure | n. | 措施
charge | v. | 收费
issue | n. | 议题
account for | phr. | 占（比例）
```

### GitHub Actions 构建

1. 在自己的 fork 里启用 Actions。推送代码到 main，或在 Actions → CI → Run workflow 选择 main 手动运行。
2. CI 使用 JDK 21、Android SDK 36，执行单元测试、构建并核验 Debug APK。成功后在本次运行底部的 Artifacts 下载 WordDrill-v2-debug-apk，解压得到 app-debug.apk。无需本地 Android SDK。
3. 独立包名 `io.github.liuminxin45.worddrill`，不覆盖原版，也不继承它的数据；已停用原版主应用更新。Debug APK 仅适合试用，不同构建的临时签名可能不同，覆盖安装前请先导出学习数据。

### 可选：长期安装

Release 工作流在手动触发或推送 v 开头的标签时执行。它不创建公开 Release。未配置签名时只生成临时签名的 preview APK，不适合长期覆盖升级。要保留跨版本更新能力，应使用自己的固定签名，不用上游仓库公开的调试密钥。在自己的仓库 Settings → Secrets and variables → Actions 配置：

- WORDDRILL_KEYSTORE_B64：自有签名库的 Base64 内容。
- WORDDRILL_STORE_PASSWORD 和 WORDDRILL_KEY_ALIAS：签名库密码与别名。
- WORDDRILL_KEY_PASSWORD：可选，不填则使用签名库密码。

仅从已信任的代码运行带签名的工作流。密钥请另行安全备份，切勿提交到 Git 或放在公开日志中。

### 上机检查

用独立词库先试 100 词；切换静音、重听、暂停和恢复时，应只听到当前单词。答错应显示正确答案；退出后回到词库核对进度。再用至少 1000 个不同词头且有充足不同释义的词表试大轮次。构建通过不代表已验证真机语音、音质或流畅度。
