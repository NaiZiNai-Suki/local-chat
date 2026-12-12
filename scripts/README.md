# 下载 Robolectric 离线测试依赖

单元测试使用 Robolectric，需要两份 `android-all-instrumented` jar。
它们体积很大（合计约 300 MB），**不入库**，首次跑测试前执行本脚本即可。

```powershell
powershell -ExecutionPolicy Bypass -File scripts/fetch-robolectric-deps.ps1
```

脚本会下载到 `gradle/robolectric-deps/`，并校验 SHA-256：

| 文件 | SHA-256 |
| --- | --- |
| android-all-instrumented-13-robolectric-9030017-i6.jar | `3E2BD0BE7324958905B55658098120B461ACE976DE1AF3E242890782970E766C` |
| android-all-instrumented-14-robolectric-10818077-i6.jar | `7D7C075C4194778786C3E00E7AAA4F44FEB6A5BE68C0B194F5043A762C3F0927` |

来源：Maven Central 的 `org.robolectric:android-all-instrumented`（脚本默认走阿里云镜像）。
