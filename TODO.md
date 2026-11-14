# TODO

- [ ] 8111 手写 JSON 解析全量迁移到标准 JSON 库：`State`/`Indicators`/`MapObj`/`MapInfo`/`.wpr` meta。
  用户 2026-11-14 拍板不再保持零依赖、有库优先用库；排在飞行记录特性之后，独立任务。
  迁移时注意 20Hz 热路径分配、Java 8 兼容、`dep/` 与 dist 打包。
- [ ] FM 缺失/损坏缺语音告警：目前只有右下角 toast 提示（`Controller.fmChangedHandler`
  在 `FM_CHANGED` 广播 `isMissingLike` 时调 `NotificationService.showBottomRight`，
  文案 `Lang.fmMissingToast` / `fmCorruptToast`），尚未接入 VoiceWarning 语音播报。
  触发点同 toast：FMManager 广播 FM_CHANGED，换机才触发一次，天然不刷屏。
