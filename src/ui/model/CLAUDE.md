# 数据字段（ui.model）

`FieldText` 把一个 cfg 数据行（`FieldDef`：名称、来源、单位、精度、`:visible-when`、`:na-when`）变成可画的字符：每份 Frame 调一次 `update()`，返回画面是否需要重画。飞行信息、动力信息和 MiniHUD 的数据字段共用它，不要各自再写一套格式化。

- 缺失值（NaN）和 `:na-when` 成立时显示 "-"，时间格式缺失显示 `--'--`。
- 单位、精度可以随机型变化（进气压 Ata / psi），由 `:unit-source` / `:precision-source` 指定。
- 数字写进复用的 `char[]`，热路径不产生字符串。
