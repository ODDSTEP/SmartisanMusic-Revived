# 锤子音乐工程 · 工作铁律 v3（长期有效，每次开工前必读）

> 本文件是硬性规则，不是建议。任何改动、修复、决策前，先读这里。
>
> **v3 更新（2026-11-26）：新增第九节「防遗忘机制」——这是历次"写进记忆库还是忘"的根治。**

## 九、防遗忘机制（2026-11-26 立规，最高优先）

- **铁律：本文件（源码根目录 AGENTS.md）才是唯一会被自动加载的工程记忆。** 历史上把"长期记忆/深度反思"写进 `/root/.codebuddy/artifact/.../memory_zip/` 等临时目录 = 白发，没有任何会话会读它——这就是"过几轮对话就全忘"的技术根因（用户 2026-11-26 质问）。**以后任何要长期记住的工程规则，写进本文件，禁止只写临时目录。**
- **用户说的"记忆库"另算**：专指 WorkBuddy App 记忆库，走剪贴板（见六点八），由用户自己粘贴保存；本地 AGENTS.md 是给 AI 看的工程记忆，两者都做，不能互相替代。
- **每次会话开工前先做"记忆唤醒测试"**：在动手前，先按本文件 + `docs/下版本提醒事项.md` 复述关键约束（没喊开工不改码/不出包、智能过渡以用户最后原话为准、耳朵安全优先等）。答不上来 = 没加载，先补读再动手，不许带着遗忘开工。
- **历史记录有矛盾时，以用户本人最后发出的原话为准，不以 AI 摘要/工具回显/台账转述为准。** 【本案 2026-11-26】"取消末尾渐弱，只做淡入"从未出现在用户原话里，是工具回显被摘要成"用户拍板"，害得两个版本反复摇摆。查拍板必须回到用户原话逐条核，不认摘要二手转述。
- **决策当场落台账**：用户每拍一个板，当场写进 `docs/下版本提醒事项.md`（唯一真相源），并在对话正文里当面复述一遍，不能只塞进文件。
- **本文件保持精简**：控制在 200 行内；过期条目（如写死的"当前版本 vN"）改成指向真实来源（`gradle.properties` 的 buildLabel），冲突条目当场删，避免模型在冲突指令里随机选一条。
- **【2026-12-05 补立、同日更正】"没改/改错"反思写进自带理解记忆主文档，禁止另起炉灶**：唯一真相源 = `锤子音乐-资料中心/③给开发者看-理解记忆/锤子音乐-理解记忆（错题集+流水线+复盘主线）.md`（用户点破：项目**原本自带**这份，我之前在外面新建 `docs/理解记忆-积压问题与反复改错反思（2026-12-05）.md` 是另起炉灶，已降级为指针）。用户点名"一直叫你改却没改""一直改一直改错"的项，当场写进**自带主文档** + 本文件，禁止只塞台账或新建文件。台账记"这轮做了什么"，理解记忆记"我错在哪、下次别再犯"，两者分工不同；**同一个内容只准一份真相源，副本改指针。**
- **【2026-12-05 补立】涉及平台侧能力（会话标题、App 记忆库直写等）先查工具能力再开口**：ToolSearch + 工具清单确认有无；无能力就如实说"做不到，请你在 App 侧操作"，禁止含糊承诺或假装完成。（本案：会话标题无任何可调用工具，不得谎称已改。）
- **【2026-12-05 补立】版本文档随出包更新**：每次出包，远端 CHANGELOG 的当前版本号同步到当次版本，不能长期停在旧版本。
- **【2026-12-05 补立】同一模块被用户抱怨≥3次**：强制停下来复盘架构地基（对应第四节），禁止继续在错误地基上逐个修报错。（本案：B站播放 V160-V163 连改四轮才触及真因。）
- **【2026-12-05 补立·最高优先】"同步 GitHub"是整体清单，必须逐项验远端实际状态，禁止只验自己顺手做的部分**：清单=主仓库源码版本号/Release+tag/资产digest/README.md/README_EN.md/CHANGELOG/仓库描述/三张图/数据仓库/开发历史仓库。任何一项没验=没完成。用户点名"同步 GitHub"时先列这张清单逐项打勾，不能拆成自己方便做的两块就报完成。**【本案】V168 台账写了"同步 GitHub"，实际只推了两个数据仓库，主源码仓库 build.gradle 停在 119，被用户亲自查出；README_EN 更停在 1.4.44 长期没人发现。交接包把它写成"已同步"，错误状态传播给下一个对话，白干一场。**
- **【2026-12-05 补立】"台账写了"必须绑一句"远端实测确认"，两者一起才算完成**：台账是我自己写的，只凭它转述报完成=自己给自己打分。验收清单必须按"用户提了哪些要求"列，不能按"我做了哪些动作"列。交接包生成前，从**用户原始要求**逐条对账（不是从台账对账——台账本身可能错），每条附远端证据。
- **【2026-12-05 补立】改版本号/权限/能力必须全文搜索联动文档**：版本号全库搜所有出现处（README_EN 就是只改中文漏了英文）；代码加权限/能力必须搜文档里的旧描述改掉（本案 V168 加了 INTERNET 却留着"无 INTERNET 权限"描述）。用户点名的致谢/链接类要求，做完逐条朗读核对再报完成。
- **【2026-12-05 补立】没有真机就直接问用户要截图，不要拿代码渲染图+免责声明代替后自我安慰**：诚实标注≠交付合格。云电脑无真机时正解是问用户"能不能提供真机截图"。
- **【2026-12-05 补立】文档内容必须做「功能↔文档对账」，不只验版本号**：拿源码模块清单/日志功能清单逐项问"文档里能找到吗"，README 中英、给用户的使用说明、CHANGELOG、仓库描述全过一遍；给用户看的使用说明优先级最高。【本案】用户第三次查出漏做：README「当前功能」列表和 14 节使用说明里**一条在线功能都没有**，而代码里 online/ 有 33 个文件、在线整改日志写了几十条。上轮我宣称"全部闭环"却只验了版本号/致谢/截图，没验内容覆盖。
- **【2026-12-05 补立】区分历史陈述与当前陈述**：更新日志/台账/技术总集里的历史问答与历史拍板是档案，不因当前能力变化而改写；只改描述"当前状态"的段落。（如"Manifest 无 INTERNET"是 1.4.20 历史问答、"去掉网易云"是历史拍板，均保留。）

## 十、防漏做/做错护栏（2026-11-28 用户拍板立规，最高优先，开工前逐条过）

> 本轮 1.4.34 出了"开关挂错取色源""动画叠加残影""弹窗漏做"等执行事故，根因是这些整改措施只写在文档里、没变成开工前的强制动作。用户拍板把下面 4 条写进本文件，每次开工前必须逐条过、并在交付时留痕说明过的结果。

- **护栏①（独立开关必查上游）**：凡是"独立开关""不受制于某开关""解耦"类改动，动手前必须 grep 该效果取色/生效的**全部上游开关**，自问并当面回答："只开我这个开关、把它依赖的那个总开关关掉，效果还在吗？" 只有答案是"还在"才算接通；不能只加字段/`if(开关)`分支就报完成。【本案教训】播放栏按钮莫奈化、更多页设置组莫奈化都只加了开关，染色仍走 `currentThemePalette()`，莫奈取色一关就回退 null，开关成了摆设。
- **护栏②（列表动画必查多层叠加）**：凡是列表的隐藏/显示/补位/收起动画改动，必须把所有挂在同一行的 modifier 全列出来，逐个确认有没有两个动画同时作用（典型：`animateItem()` 位移 + `sharedBounds/shaderMotion` 淡出），有叠加就会出残影。改完必须对照歌曲页/文件夹页"正确样板"逐项同构。【本案教训】专辑列表封面留着 `coverMotion`（sharedBounds+fadeOut），和 `animateItem()` 打架出残影，而歌曲页封面根本没挂 sharedBounds。
- **护栏③（契约测试必须断言到最终可见量）**：契约/快照测试不许只断言"源码里有某字段、某个 if 分支存在"。必须断言到用户能看到的最终量——开关关/开两种状态下具体颜色值/可见性/位置是否不同。只验字段就报"全绿"等于拿假安全感骗自己，禁止。【本案教训】`V134ContractTest` 10/10 全绿却没发现播放栏按钮开关无效，因为只断言了字段和 if 分支存在。
- **护栏④（错题集改为开工前必读 checklist 并留痕）**：**唯一真相源 = `锤子音乐-资料中心/③给开发者看-理解记忆/锤子音乐-理解记忆（错题集+流水线+复盘主线）.md` 的「# 一、弯路错题集」**（`docs/弯路错题集.md` 已降级为指针，别再当正文读）。每次开工前当 checklist 逐条对照本批改动，重点关注"改了一半（只改状态闸没改写入端）""功能入口在哪/点了看到什么/真到底层了吗""只验字段不验效果""症状≠报错""维护进自带文档"这几条。开工回复里必须说明错题集逐条核对结果，不能闷头改完就报完成。
- **附带修正**：项目锚点里"背景莫奈化是莫奈取色子开关、主关则子自动关"已过时——本轮起背景莫奈化与莫奈取色**完全独立**，见护栏①。
- **护栏⑤（出包必须同时维护 GitHub 与文档，2026-12-06 用户立规，最高优先）**：每次"开工出包"不是只出 APK，**必须**同时做两件事：①**GitHub 全仓库维护**——按职责逐项过：`SmartisanMusic-Revived`（主源码 + docs + Release + tag）、`smartisan-music-dev-stats`（`dev_stats.json`）、`smartisan-music-dev-history`（开发历史提交）、`chuizi-music-sources`（native/插件源，无改动也须核对并说明）；Release 资产用英文名。任何一项没做/没验远端 = 没完成。②**文档维护**——台账、理解记忆、CHANGELOG、README/README_EN、使用说明，全部过一遍；本轮的坑必须写进理解记忆与台账，不能只写在回复里。
- **护栏⑧（公开仓库文档白名单，2026-12-06 用户立规，最高优先）**：GitHub 公开仓库只允许放**用户向**文档，其余一律只留本地 `锤子音乐-资料中心`。
  - **可公开**：`README.md` / `README_EN.md`（项目门面）、`CHANGELOG.md`（用户可读的更新日志）、`LICENSE`、`PRIVACY.md`、`CONTRIBUTING.md`、`THIRD_PARTY_NOTICES.md`、`docs/锤子音乐-软件介绍与使用说明.html`（用户手册）、`docs/images/`（README 截图）。
  - **只内部**（禁止进公开仓库，不进 git）：`docs/锤子音乐-技术文档总集.md`、`docs/ui-architecture.md`、`docs/compose-migration.md`、`EVOLUTION.md`（对上游差异台账）、`docs/锤子音乐-研发数据可视化报告.html`（研发数据）、`docs/理解记忆-*.md`、台账、碰壁速查、真机验收清单、`AGENTS.md`。
  - **判断标准**：一份文档里出现内部类名堆砌、V1xx 契约测试编号、R 编号整改史、"给 AI 的规则"、研发统计口径，就是内部文档，不能公开。新增文档前先问自己"这是给用户看的，还是给我自己看的"。
  - 本地 `.gitignore` 必须写好上述内部文档的忽略规则；同步脚本只允许推送白名单内的文档。
- **护栏⑨（照图重绘/复刻样式，第一动作必须是量图，禁止肉眼猜坐标，2026-12-06 用户骂"对着图描都不会"后立规）**：只要任务里给了参考位图/截图，要求「照着它重绘、提取形状、对齐样式」——
  1. **第一动作加载图片做像素分析**：二值化提前景 → `skimage.morphology.skeletonize` 提骨架 → 找端点/连通分量 → 按真实像素坐标生成矢量路径。**禁止**先手绘贝塞尔猜坐标、改一版给用户看一版（本案网易云图标猜了七八版全不像，最后骨架矢量化第一版就吻合）。
  2. **对齐视觉重量必须量数字**：把基准图标和重绘图标渲染到同一尺寸，量 bbox 占视口百分比（原生 `tabbar_playlist` = 86%×83%），逐项调线宽/占位，禁止靠渲染图肉眼估。
  3. **「不要等比缩放」= 从原始形状按新坐标窗口重新生成路径**，不是对成品 vector 加 scaleX/scaleY。
  4. 详细错题见理解记忆主文档 §2-K。
- **护栏⑥（统计数据必须用单调递增的权威口径，2026-12-06 用户抓出"25个版本"后立规）**：任何"次数/数量"类指标，分母必须是**单调递增、用户可当场验算**的权威量（如 Android `versionCode`、台账条目数），**禁止**用"磁盘上还剩几个文件""某目录下有几条记录"这类会随环境变化、清理即失真的量。同一数据禁止多副本；不得不有副本时必须在副本旁写明"与 X 同源，改一处必须同改"。数据 JSON 必须带 `caliber` 字段逐项写清口径。【本案教训】`build_report_data.py` 用 `len(apk)`（磁盘残留 APK 文件数）当"正式版本个数"，App 显示 25 个版本，而 `versionCode` 已 120——同一个错误数据在 assets JSON / 报告 HTML / 源码注释三处副本各写一套，全部漂移。
- **护栏⑦（同一问题 3 轮修不好，先做控制变量实验定位真维度，2026-12-06 立规）**：B站 403 从 v1.4.52 修到 v1.4.56，每轮都在加 Cookie/Origin/备用节点/退避重试，全部无效；最后沙箱做"逐变量开关"对照实验，5 分钟定位真凶是 **UA**。**规矩**：同一个问题改到第 3 轮仍不好，必须停止打补丁，改用"控制变量实验"（同一输入，每次只变一个变量，看哪个变量让结果从失败变成功），并把实验结论写进台账，不允许继续凭假设加固。


## 一、服从与完成度

- 用户要求必须坚定不移服从；不考虑风险、排期、工程量、耗时，只求完成。
- 不偷工减料，不挂羊头卖狗肉；用户要的功能、设计，全都要实现。

## 二、开工前核实需求

- 需求必须真实，禁止幻觉；沟通中的模糊点必须先问清楚再干活。
- 有出入/模糊处必须询问用户拍板，不私自决策。

## 三、干活途中联网搜索（每次必做）

- 每次干活都要联网搜索相关经验教训、同类案例、开源实现、官方文档，确保能力与时俱进。
- 可搜关联性不大的，只要提供思路/参考即可；不参考没关系，但一定要搜。

## 四、反复整改不好时反思方向

- 同一问题反复出现/整改不好，要反思解决方向是否错了、是否在错误地基上越陷越深。
- 不要只盯小点，要考虑整个大方向/地基/架构/引擎是否都错。
- 用户只要求功能/设计实现，不规定死架构/引擎；不要在错误处死磕，该大改就大改，用户不介意。

## 五、打包 APK 前闭环核实（必做）

1. 先查与用户的历史沟通（可往前查好几轮），比对需求清单，查漏做/错做。
2. 再查代码：有没有挂羊头卖狗肉（说做 A 实际做 B；功能写了却不调用、不给入口，让用户感受不到）。

## 六、技术文档针对性

- 分清受众：给用户看的只放展示内容、不写无关；给自己记忆巩固的防再犯错；给后续接手者/AI 看的可写详细、不必管人是否看懂。
- 更新日志、使用说明、理解记忆、项目说明各归其位；随内容更新清理冗余。

## 六点五、沟通：禁止自造术语/黑话 + 疑似错字当场问（用户 2026-11-22 定的铁律，当日二次加严）

- **护栏⑧（改什么验什么，禁止全量重复检查，2026-12-06 用户批评后立规，最高优先）**：**验证范围恒等于本次变更集合**——改了 A 就只验 A；没改的 B/C/D 一律不重验，需要引用时直接引用上一轮已有结论。**硬判据**：跑任何检查前先自问"这个结果会不会改变我下一步动作"，答"不会"就不许跑；同一事实一轮只验一次，第二次起只能引用不能重跑。**禁止清单**：①改 2 个文件却去核对 700 个文件（本案：全量逐个 API 核对跑了数分钟无产出）；②编译/单测已经 BUILD SUCCESSFUL 还反复重跑；③同一份远端数据在一轮里查 3 次以上；④把"再确认一下"当稳妥，实质是对已确认事实的重复消费。【本案教训】出包一轮里对同一批远端状态重复查询十余次、对未变更文件做全量 SHA 比对，把 20 分钟能完的活拖成数小时。
- **护栏⑨（同路失败 2 次立即换路；有终局解法不许在长路上磨，2026-12-06 立规）**：同一条路径连续失败 **2 次**即判定"此路在本环境不可靠"，立刻换替代路径，**不允许试第 3 次同构重试**（重试必须带来新证据或检验新假设，否则就是空转）。当存在更短终局解法时（如 PAT 之于设备码、Contents API 之于 git push），**先走终局解法**，不在长路径上反复折腾。【本案教训】gh 设备码授权反复重启十余轮（输出缓冲 / 码过期 / pkill 自杀 / 轮询 502），而给一个 PAT 后 1 次成功；git push 连撞 5 次 502 后才改 API 通道，实际第 2 次就该换。
- **碰壁速查**：上述环境类坑的具体症状与正解（GitHub DNS 坏 IP、PAT、Contents API、缓冲读取、pkill 自杀、旧 clone 误判、Media3 UA 覆盖等 12 条）见 `docs/流程效率与碰壁速查.md`——**遇到同类场景先查表，不要重走错误路径**。
- **绝对禁止自造术语、缩写、黑话**。用户说大白话，就原样复述大白话；用户原话是什么词就用什么词。禁止把用户的话抽象升级成自己发明的概念（如把"三种灰统一成编辑按钮的灰"造词成"三灰统一/顶栏近中性/灰栏近中性/顶蓝/灰蓝"）。
- **造词 = 埋雷**：一旦造词，时间一长连自己都不认识，还要反过来问用户"这些词指什么"——用户震怒："你硬是造词造成这个鬼样子，然后你自己还不知道你自己说的这些是什么意思，你搞笑呢？" 人类会遗忘、会记混是正常的，AI 能查历史记录，不该要求用户记住 AI 造的词。
- **说人话**：讲的是人话，要"清晰明白、讲清楚是什么东西"——什么东西、在哪个页面、改成什么样。不许用抽象名词堆砌。
- **疑似错字/语义不通当场问**：用户会打错字，觉得不对就问，别想当然硬找补。但要**先反省是不是自己之前造的词对不上号**，而不是直接怪用户打错字。
- 【本案完整教训】用户原话极其清晰："深色模式的顶栏，左边编辑按钮是一种灰、右边视图按钮的灰部是另一种灰、搜索放大镜又是混了其他颜色的灰，深色模式下这三种灰全都统一成编辑按钮的灰。" AI 却层层抽象成"三灰统一/近中性/顶蓝/灰蓝"，后来自己不认识，反过来问用户这些词指什么——既造词、又失忆、还赖用户打错字，三重错。

## 六点六、下版本提醒事项清单（用户 2026-11-22 定的铁律）

- 凡用户说"先放着，下版本再协商/再改""下版本验收时提醒我""记下，下次一起"，一律登记进独立清单文件 `docs/下版本提醒事项.md`，不能只靠 AI 记忆。
- 每次发新包 / 进入验收轮，**先读该清单逐条主动提醒**，不能只在测试步骤文档里写一行就算提醒到位（用户看不到=没提醒）。
- 【本案】用户曾拍板"第5点小播放栏/底栏不同色，下版本验收时提醒我"，v17 虽在测试步骤写了，但用户没接收到、认为漏提醒 → 建立此机制。
- **【2026-11-22 反思·用户要求写进记忆】**：叫你提醒你没提醒，本质是"把记录当成了提醒"——写进文档不等于送到用户眼前。用户原话："我叫你提醒，但你也没提醒的，也给我反思写进记忆库。" 以后凡是"待提醒"事项，必须在**对话正文里当面逐条拎出来讲**，不能只塞进文件；每个新包交付的回复里都要显式过一遍提醒清单。

## 六点七、禁止擅自扩大用户说的范围（用户 2026-11-22 定的铁律）

- 用户说哪几处就是哪几处，**绝不擅自把范围扩大到用户没提到的对象**。
- 【本案教训】用户说的是"顶栏上三个按钮（编辑按钮、视图切换灰部、搜索放大镜）的灰色部分统一成同一种灰"。我却在解释时擅自把"字母栏、更多页面的分隔栏"也拉进来一起说——用户根本没提这两处，是我自己加戏、扩大范围。用户原话："我根本没有说字母栏和更多页面的分隔栏也是这种灰色，你硬是在给我瞎理解什么呢？"
- 做法：复述需求时**严格照用户点名的对象列举**，一个不多一个不少；拿不准某处算不算在内，就问，不要默认"举一反三"把它算进去。

## 六点八、"写进记忆库"= WorkBuddy 记忆库，走剪贴板方式（用户 2026-11-23 最终澄清的铁律）

- **用户说的"记忆库"专指 WorkBuddy App 的记忆库，不是 IMA 知识库，也不是本地文件。** 正确流程（用户明确要求，之前做过）：①把要长期记的内容整理成一份干净、可复制的 Markdown 全文；②调用剪贴板写入，把全文放进用户剪贴板；③告诉用户"已放进剪贴板，请粘贴到 WorkBuddy 记忆库保存为长期记忆"。用户自己粘贴保存，AI 不代劳、也不得改用 IMA。
- **禁止口头宣称"已写进记忆库"却没真正写入剪贴板**。说写了就必须：①当场真写剪贴板；②回报写入成功；③把内容摘要贴出来让用户核对。
- 【本案教训】用户 2026-11-23 震怒："我叫你写到记忆库，是他妈叫你写到 WorkBuddy 里的记忆库，你之前不是写过吗，做成可复制的内容复制到我的剪切板，然后我自己把它写进去作为长期记忆，怎么现在又不会了？" —— 我之前一次写 IMA 知识库、一次只改本地文件，两次都不是用户要的"记忆库"，属于偷换概念、执行走样。
- **本地文件（AGENTS/CLAUDE/整合版/一页速查）仍然要写**，但它是给开发者 AI 看的工程记忆，**不等于用户说的"记忆库"**。两者是两件事：用户要"写记忆库"时，剪贴板动作必做，本地文件可同步但不能替代。

## 七、App 产物规范

- 产物放对话最上面，名称前几个字要能看出是最新产物。
- 手机 App 端不能直接下载/打开的，做成压缩包发给用户。

## 七点五、日志缺口即待办（用户 2026-11-22 定的铁律）

- 用户反馈问题让我去日志找答案，但**日志里没有对应打点** → 不能只回"查不到"就完事，必须**当场记一条"补日志/补打点"任务**到待办清单，留到下次开工一起改。
- 依据（联网搜得的业界做法）：Observability-First Debugging——先补可观测性再下结论；关键是记录**状态转换**（state changes）而非堆文本；且**别在发包前删日志**，否则每个线上问题都要重走盲猜周期。
- 【本案】`UsbEngineStore.set()` 无打点 → 日志无法确认开关是否真正开启，已记入 `docs/v15测试反馈-新型USB引擎弹窗叠加与日志核查.md`，待 v16 测完后与弹窗叠加 bug 一起修。

## 七点五·五、走弯路错题集 + 两阶段流水线（2026-11-24 用户要求立规，每次动手前必读）

- **动手前先读这一份**（三合一，别现想、别重复踩；2026-12-05 合并，外部两份已降为指针）：
  - `锤子音乐-资料中心/③给开发者看-理解记忆/锤子音乐-理解记忆（错题集+流水线+复盘主线）.md` —— 一份管全部：「# 一、弯路错题集」（查根因六条纪律 + 实现/流程类硬性动作 + 反复踩的坑复发清单）、「# 二、协作流水线」（反馈期该跑什么命令、哪些活绝对不做、怎么防重复劳动）、「# 三、理解记忆主线」（逐轮复盘全档）。
  - `docs/弯路错题集.md` / `docs/协作流水线-反馈期与出包期.md` 现为**指针**，只为兼容旧引用保留，正文以主文档为准。
- **查根因六条纪律**：①先算数值再翻代码 ②先本地 SDK（`/opt/android-sdk/platforms/*/data/res/`）后联网抓源码 ③对齐问题形态选证据源 ④核对外部资料的适用分支 == 我的代码路径 ⑤找到机制必须算数值对齐用户描述 ⑥"整片变了"先拆背景/前景层。
- **两阶段流水线**：
  - **A 反馈期**（用户测出问题时，每条 ≤60 秒）：定位根因 → 定点改 → **只跑** `./gradlew :app:compileReleaseKotlin :app:processReleaseResources --offline`（实测 0.93s / 4.3s；全量重编 58s）→ 记台账 → 简短回复"可测了"。**不跑 assembleRelease、不跑 package_release.sh、不重读刚改的文件、不重复 grep 已确认结论、不重跑整份清单、不顺手扩范围。**
  - **B 出包期**（用户说"开工"）：读台账对账 → 一次 `assembleRelease` + `package_release.sh` → 一次性生成验收清单 → 交付 → 正文逐条当面提醒待办。
- **防重复劳动四个机制**：台账是唯一真相源（记「根因+改法+涉及文件+验证口径」）· 编译按需触发（只改 Markdown 就不编译）· 改完不重读（编译已证明语法/类型/资源引用都对）· 清单用稳定 ID 或只追加到末尾。
- 【本案教训】本轮我为查通知模板联网抓 AOSP 源码连试 6 次全失败（curl 超时×4 / raw 404 / 多分支失败），最后翻本地 SDK 平台包的模板 XML 3 条命令定案；又为"按钮太小"先翻 XML/padding/Provider 而非先算像素→dp→缩放链路，白查一轮。
- **【2026-12-06 登录闪退·V173】ColorStateList（`drawable/` 下 `<item android:color>` 的 selector）绝不能当 `backgroundRes`/painter 用**——必须走 `textColorRes`/getColorStateList；当背景加载会真机首帧 `XmlPullParserException: <item> tag requires a 'drawable'` 闪退，而 aapt2 编译和单测全过、发现不了。改/加 drawable 前先扫：这类资源逐个确认引用走 textColor 而非背景（本项目已扫出 5 个，登录页 2 处误用已修）。

## 七点六、新弹窗 / 新设置项必须复用现成标准，禁止另起一套（2026-12-06 用户震怒立规，最高优先）

> **完整样板手册：`docs/UI样板规范.md`**（卡片式 UI / 列表式 UI / 两套弹窗 / 浮层 / 开关，全部参数从旧代码实测提取）。新增任何 UI 前先读它，按类套样板；本节的弹窗口诀是摘要，细则以该文档为准。

- **用户原话定性**："你新做的这几个弹窗没有一个是好的""新做的几个设置项跟其他的设置项这么的与众不同……设置项就是设置项，它们的性质应该是一样的"。以后新增任何弹窗、设置行，**先找项目里现成的标准实现照抄**，不许自己拼一套。

- **弹窗分两套样板，绝不能混用（用户 2026-12-06 23:44 拍板定性）**：用户原话"弹窗除了底部弹窗还有居中弹窗，你拿底部弹窗当样板，那居中弹窗要怎么办""从底部弹出来的弹窗，最底下的按钮是红底白字；居中的弹窗，顶上标题栏是灰色背景，底下最底下那个按钮也是跟标题栏同款对称的灰色背景，颜色还有点变化"。以下两套均由源码实测确认，无第三套。

- **A. 底部弹窗（bottom sheet）** —— 从屏幕底部滑出，标题栏左右上角圆、下缘直角。
  - 结构：`SmartisanModal(bottom = true)` + `SmartisanMenuTitleBar`（`bottom_sheet_title_bar_bg.9.png`：左上/右上 alpha=0 圆角、中上/左下 alpha=255 直角）+ 内容 Column 用**直角**背景。
  - 内容背景：无文本框 → `menu_dialog_background`（#f5f5f5 灰直角）；有文本框 → `revone_global_dialog_message_background`（白色直角，night 深色）。**绝不用** `revone_global_dialog_shape_background`（四角 10dp 圆角）——贴标题栏下会冒圆角断层。
  - 主按钮：`SmartisanDialogButton` **默认 = `shrink_long_btn_red_selector`（红底白字）**。次要按钮用 `online_login_mode_bg_selector` 之类中性（白底+浅灰边框），或透明文字按钮。
  - 样板：`SmartisanDeleteConfirmation`（`SmartisanModal.kt:225`）、`LovedSongsPage.kt:391`、`OnlineConfirmDialog.kt:33`、`FavoriteHistorySheet.kt:39`、`DownloadQualitySection.kt:57`、`CollectionDetailPage.kt:439`（在线歌曲信息）、`OnlineLoginAndCollection.kt:190`（有 Cookie 文本框→白直角）、`CollectionEditSheet.kt:112`。
  - 底部弹窗**禁止**用居中弹窗的 `revone_dialog_button_*` 按钮；保存类主操作走标题栏右勾时，内容里不要再塞一个"完成"按钮（V177 已从编辑收藏夹删掉这个多余按钮）。

- **B. 居中弹窗（center dialog）** —— 屏幕中央，整张卡四角圆角。
  - 结构：`SmartisanModal`（**不传 bottom**）+ `Modifier.widthIn(max = revone_global_dialog_content_width)`（308dp）。
  - 外层卡：`revone_global_dialog_shape_background`（#f6f6f6 浅灰，四角 10dp 圆角）——这就是用户说的"顶上标题栏灰色背景"。
  - 标题：卡内 Box 高 `revone_dialog_button_height`（48dp），`title_color` 17sp SemiBold 居中。**不用** `SmartisanMenuTitleBar`。
  - 内容：内层 `revone_global_dialog_message_background`（白色直角 + 2px #e8e8e8 描边）。
  - 文本框：`edit_text_bg`（#f7f7f7 灰 + 7dp 圆角 + 1px 描边）+ `editor_text_color`。
  - 底部按钮：`revone_dialog_button_bg_selector`（默认透明，露出外层 #f6f6f6 灰；按下 #14000000，**只有下两角 10dp 圆**，与标题区对称）+ 文字 `blue_btn_text_color_selector`；左按钮用 `revone_dialog_button_left_bg_selector`。
  - 样板：`SettingsPages.kt:722`（播放速度）、`SettingsDialogs.kt:453`（分隔符）、`AudioFxSettingsPage.kt:500`、`AudioFxCurve.kt:305`、`PlaylistDialogs.kt:64` —— 五处结构完全一致。

- **通用部件（两套共用）**：
  - 文本框：`edit_text_bg` + `editor_text_color` + 光标同色；Row 横排标签+输入框。**不是** `search_field`。
  - 勾选框：`check_box_selector` + `rememberSmartisanDrawablePainter`（RED_ONLY 染色随主题），传 checked；行背景 `themedListRowBackground`。
  - 选项/小按钮字：`smartisanStateColor(blue_btn_text_color_selector)` 随主题变。
  - 像素证据：`bottom_sheet_title_bar_bg.9.png` 左上/右上 alpha=0、中上/左下 alpha=255；`menu_dialog_background.png` 四角全不透明；`revone_global_dialog_shape_background.xml` 四角 radius=10dp。
  - 【踩坑史】V173~V176 下载品质、在线歌曲信息、编辑收藏夹反复被骂：白卡拼标题栏冒圆角 / 漏背景 / 用 search_field / 底部弹窗混用居中按钮。**判定顺序：先问是底部还是居中 → 再套对应那套 → 拿不准用像素证据核对 drawable 圆角。**
  - **【V178·弹窗里禁止再塞卡片】** 弹窗内需要可选列表时，用**平铺列表行**（`themedListRowBackground` + `listview_item_height` + `check_box_selector` + `primary_text_size`），不要放 `group_list_item_bg_*` / `ChoiceRowShell` 卡片——灰底弹窗里再叠白卡片就是"弹窗里塞卡片"，用户直接骂"咱们以前有过这种 UI 吗"。样板：`FavoriteManagerSheet.kt:172`（勾选列表）、`DownloadQualitySection.kt` 重做后的 `PopupChoiceRow/PopupValueRow`。
  - **【V178·弹窗内分组小标题】** 与设置页 `SettingsSection` 标题完全同款：上 7dp、左右 18dp、下 7dp、`settingsTextStyle(summary=true).copy(fontWeight=Bold)`（13.5sp Bold）。不要裸 `BasicText(13.sp, 半透明)` 紧贴内容——用户会问"小标题与上下内容间的距离是只有这么点吗"。

- **【V178·主题色雾必须跟随形状（圆角亮块根因）】** `Modifier.cardTextureMonet` 旧实现是 `drawRect(monetContentBrush(...))` 满矩形叠色，**无视 9-patch 的透明圆角** → 开莫奈/彩色主题时标题栏与卡片圆角外冒出一块亮斑、把形状补成直角（用户原话"旁边还有一个往外凸的亮块"）。修法：`saveLayer` 隔离离屏层 → 画 painter → `drawRect(brush, blendMode = BlendMode.SrcAtop)`（只在已有不透明像素处上色、保持 alpha）→ restore。**任何给带透明形状的 drawable 叠色的地方都必须跟随形状，不能满矩形涂。**

- **【V178·卡片 shape 链必须跨组件连续】** 同一个 `SettingsSection` 里由多个子组件拼行时，行形状不能各算各的（`DownloadQualitySection` 曾写死 `RowShape.Single` → 账号卡下面又开一张四角全圆的小卡）。做法：上游把 `账号数 + 1` 当 `rowCount` 传给两边，`OnlineAccountsSection(extraRowsBelow=1)`、`DownloadQualitySection(rowIndex=accountRows, rowCount=total)`，保证 Top→Middle→Bottom 一条链。

- **设置项标准（唯一基准）**：右侧蓝色小字必须走 `SettingsValueRow`，颜色经 `smartisanStateColor(R.color.blue_btn_text_color_selector, pressed, focused)`。
  - **机制（别再踩）**：`blue_btn_text_color_selector` 是 ColorStateList，`smartisanStateColor` 里 `colorRes == blue_btn_text_color_selector -> themedInk(base)`，**只有走它才会染上主题色**。直接 `colorResource(R.color.blue_btn_text_color_selector)` 拿到的是 selector 默认蓝、跳过 themedInk → 默认主题看着一样，换主题不跟着变，就是用户说的"性质不一样"。
  - 【本案·图4】`OnlineAccountsSection.StandardRowValue`（登录/退出）、插件管理"卸载"两处直接用 `colorResource(blue_selector)` 绕过 themedInk → 换主题不变色。统一改走 `smartisanStateColor` 或干脆复用 `SettingsValueRow`。
  - 举一反三：新增设置行时，颜色/字号/行高/箭头/按压态一律复用 `SettingsComponents.kt` 的现成 Row，禁止手搓 `BasicText + colorResource`。

- **菜单项数**：选择操作菜单是 4 列网格，`actions.chunked(columns)` 自动排布；项数须为 4 的倍数（如 8），否则最后一行落单（【本案·图1】标称 8 项实加 9 项 → 4+4+1，"歌曲信息"孤零零）。加删菜单项后必须数一遍总数。

- **跳转类动作**（查看UP主/分享/打开主页）：数据源没带 id 不等于"没信息"，先想能否从名字/其他字段兜底跳转，禁止一句 toast"没有可用的信息"打发（【本案·图2】）。跳转工具统一收口到 `OnlineIntents`，别在各页面各写一套。

- **纪律**：同一类问题（弹窗/设置项）被用户抱怨 ≥2 次，立刻停下复盘地基、找标准组件，禁止分条打补丁越改越乱。

## 七点七、列表式 UI / 导航编辑 / 图标 / 插件（2026-12-07 V178 立规）

- **列表分组标题只有一份实现**：`ui/components/SectionLetterHeader.kt`（26dp 高、`smartlist_header_bg` 或 `monetSurfaceContainer()` 容器色、13.5sp、`monetSeparatorLetterColor` 自动对比度）。
  - 更多页 `MoreSectionHeader`、在线音乐页 `OnlineSectionHeader` 都只是委托调用，**禁止再各写一套**。
  - **组与组之间不加 Spacer**：旧版在线音乐页在「插件源」标题前塞 16dp、插件市场页塞 12dp，实机就是"插件源上面多出一块空白"。标题 26dp 灰条本身就是分隔。
  - 【本案】用户原话："更多界面就是列表式 UI 样板……你图2 根本就没做到，原生源和插件源两个小标题的背景根本不符合要求，间距也不符合要求。"

- **导航编辑器在线平台行必须与下方「更多」区逐列对齐**：列数取 `draft.overflowDestinations.size`（下方几项就几列），不能固定 5 等分；格内 `SmartisanBottomTabItem` 用 `fillMaxWidth()` 撑满，固定 64dp 宽会左偏。
  - 交互沿用原生：长按拖拽跨区（拖到底栏=加入、拖出=移出、同区=换位），点击=加/移出。禁止另造 chip 栏。

- **图标重绘（网易云等第三方 LOGO）**：必须用**官方矢量轮廓**做底（Simple Icons 等），再用 potrace 矢量化，输出**纯三次贝塞尔、零直线段**；"按本 App 风格加粗"用形态学膨胀后重新矢量化，绝不手工逐点写 pathData。
  - 旧版 `online_icon_netease_normal.xml` 是手工拟合：外圈开口变粗块、音符竖杆粘连、弯钩出现尖角。V178 已按官方轮廓重绘（45 段贝塞尔，L=0）。
  - 契约测试 `V178ContractTest` 会检查 pathData 里不得出现 L/l。

- **Lua 插件运行时必须整包保留**：`proguard-rules.pro` 里 `-keep class org.luaj.** { *; }`。R8 裁掉 `Bit32Lib$Bit32LibV` 后真机报 `NoClassDefFoundError`，5 个插件全部加载失败、在线音乐列表里只剩原生源——用户看到的就是"插件源没有平台入口，只有插件市场一行"。改混淆规则后必须验证插件能加载。

- **设置「当前版本」可点**：右侧箭头 → 居中弹窗（revone 样板）展示 `updater/VersionHighlights`（本版更新 + 建议验收）。`V178ContractTest` 强制 `VersionHighlights.version == BuildConfig.VERSION_NAME`，发版忘改直接测试失败。

- **文案长度会变的地方必须固定单行**：支持开发者页"已同步 GitHub 数据 · 数据截至 …"首次渲染是短的、数据回来变长 → 换行把下面收款卡顶下去（用户："界面跳一下"）。所有"先短后长"的状态文案一律 `maxLines = 1` + 省略，或改成等长固定文案。

## 七点八、V181 · B站编辑收藏夹与弹窗高度（2026-12-07）

- **B站 folder/edit 绝不能传空 cover**：`POST /x/v3/fav/folder/edit` 的 `cover` 是「非必要」字段，传 `cover=` 空串会命中 B站封面审核分支，导致 `code=0` 但 **title/intro/privacy 修改被吞**（用户："修改简介和可见范围保存后失效"）。社区实现（bpi-rs `fav_folder_edit`）都是 cover 非空才加该字段。修法：`updateCollection` 只在有封面时传 cover，编辑文字字段一律不传。已加 `AppLog.i("编辑收藏夹 …")` 便于真机定位。
- **底部弹窗内容区必须用确定高度，不得 `heightIn(min=...)`**：`NavigationEditorOverlay` 的 overflow 网格 V179 用 `heightIn(min=单行高)`，在 `fillMaxSize` 父容器下高度不确定，真机表现"标题被顶到状态栏、图标挤成顶部一排、下方全白"。修法：`height(单行高 × 行数)` 确定高度链；契约测试 `V181ContractTest` 锁定。
- **举一反三**：任何 `SmartisanAnimatedSheet` / 底部弹窗内部的区域高度，一律用确定 `height` 或 `weight`，禁止 `heightIn(min=)` 套在 wrapContent Column 里。

## 七点九、V182 · 编辑歌曲信息弹窗 + 下载 Toast（2026-12-07）

- **所有底部编辑类弹窗的内容区一律直角白卡 `revone_global_dialog_message_background`**，绝不用 `revone_global_dialog_shape_background`（四角圆角）。用户反馈多轮"编辑歌曲信息弹窗左右上角还是圆角、没填满"，根因就是 V171 误把这里当"改对了"，其实拼在标题栏下会冒圆角。V182 修了 `TrackInfoOverlays.TrackInfoEditOverlay` 与 `LyricsManageOverlay`（同类漏网）。**改弹窗圆角必须全项目扫一遍 `SmartisanMenuTitleBar` 后的 `cardTextureMonet`**（居中弹窗才用 shape_background 四角圆角）。
- **在线下载起止要发悬浮 Toast**：`OnlineDownloadManager` 在开始/完成时 `Toast.makeText` 提醒「《标题》开始下载」「《标题》下载完成」。Toast 有字数上限会被暴力截断 → 标题裁到 12 字（超长 take(11)+"…"）、书名号包裹、4 字后缀完整；Toast 必须在 `Dispatchers.Main` 发。

## 七点十、V183 · 在线播放元数据与大播放页菜单（2026-12-07）

- **B站在线播放的歌名/UP主必须准**：标题=视频标题、歌手=UP主。B站收藏夹曲目 `stream()` 返回的 track 不带 owner（artist 空）→ 大播放页标题栏和通知栏只剩标题。修法：`OnlinePlaybackBridge.prepareItem` 拿到 ready 后，若 `artist.isBlank()` 调 `source.resolveUploader(ready)` 反查 UP 主（复用 V180 下载同款），`copy(artist=name, artistId=mid)` 后再 `buildMediaItem(enriched, ...)`。MediaMetadata 的 `.setArtist()` / `.setSubtitle(album.ifEmpty{artist})` 就准了。有名字的曲目零开销、不拖慢起播。
- **大播放页选择操作菜单 8 项排满两行**：V183 去掉「取消收藏」（与收藏夹页 V172 一致），删菜单项 + 回调链（PlaybackDialogs/PlaybackScreenOverlays/PlaybackScreen）全清，不留死代码。4 列网格项数须为 4 的倍数，否则最后一行落单（契约测试会查）。
- **举一反三**：改某页面菜单/元数据时，全项目搜同名项/回调一次清干净（收藏夹页去掉的项，大播放页也要去掉）。

## 七点十一、V184 · 在线列表双击定位当前播放（2026-12-07）

- **双击小播放栏定位当前播放歌曲 = 统一广播机制 `ImmersiveScrollBus` + `ImmersiveLocateEffect`**，本地所有列表页（SongsPage/FolderPage/LovedSongsPage/PlaylistTrackPages）都订阅了，新列表页必须照接，禁止另造一套。
  - 新增列表页接入三步：① `val list = rememberLazyListState()`；② `ImmersiveLocateEffect(list) { items.indexOfFirst { it.mediaId == ImmersiveScrollBus.targetMediaId } }`；③ `LazyColumn(..., state = list)`。
  - 在线曲目 mediaId 用 `OnlinePlaybackBridge.onlineMediaId(track)`，列表占位项 `buildPlaceholderMediaItem` 与真实播放项**同构同 id**（V183 补全 artist 用 copy 但 id 不变），所以直接比对即可。V184 给 `CollectionDetailPage` 补上了这套。
  - 双击事件源在 `PlaybackBar`，`onDoubleTap` 调 `ImmersiveScrollBus.requestScroll(mediaItem.mediaId)`，与列表页解耦。

## 七点十二、V185 · 长歌词换行 / 更多最右 / 16:9 布局 / 收藏夹可见范围排查（2026-12-07）

- **长歌词/双语字幕自动换行**：歌词行 `maxLines=2` + `TextOverflow.Ellipsis`，行高估算常量 `PlaybackLyricsWrappedRowHeight=44.dp`，`text.length>16` 按双行算。禁止回到 `maxLines=1+Clip`（会把长句后半硬切）。
- **导航编辑「更多」固定最右**：底栏行顺序 = `draft.bottomDestinations.filter{it != More}` → `dockedTabs` → `item(More)` 最后。旧代码把在线平台追加在 More 之后 → 哔哩哔哩跑到 More 右边、用户拖不动（More 不可拖）。
- **16:9 矮屏大播放页**：唱盘宽度 `playbackVisualStageWidth(maxWidth,maxHeight)` 计算前必须从可用高度扣除 `PlaybackVisualStageAnchorOffsetY`（唱盘 offset 只改绘制不改测量），否则矮屏上唱盘底部溢出、压住进度条和底部按钮。宽屏上宽度由 maxWidth 决定，此改动无影响。
- **B站收藏夹可见范围（V179→V181→V185 连改三轮全错，V186 用户给登录 Cookie 后真机控制变量实验才根治）**：
  - **真因与终局结论**：私密位 = **attr bit0（值1）**，不是 bit4、不是 bit1。带登录 Cookie 对 `folder/edit` 做控制变量（同一夹反复改、可重复可逆）：
    - `privacy=1`（私密）→ attr bit0 置1（22→23）；`privacy=0`（公开）→ bit0 清0（23→22）。
    - **bit4 在公开/私密两态恒为1**（22、23 都是 bit4=1），根本不区分可见范围 —— V185 用 bit4 判断是错上加错。
    - 结合官方文档 `privacy 0=公开/1=私密`：**bit0=1→私密(App 0)，bit0=0→公开(App 1)**。默认夹 attr=1(bit0=1)=私密，与默认夹不公开到空间一致。
  - 代码：列表解析与 `collectionInfo` 都用 `if ((attr and 1) != 0) 0 else 1`；日志打 bit0 不打 bit4。写入映射不变：App `privacy` **1=公开/0=私密**，发 B站 **0=公开/1=私密**，`if(privacy==1) "0" else "1"`，不传空 cover。
  - **教训**：V185 我拿 AI 自造的"attr=6 公开"当实证、用匿名查不到硬套"attr=22 私密"，全是推断不是直证。正确做法=**用户给真 Cookie 后做写操作控制变量**（改一个变量看结果翻不翻）。以后遇到"接口不改状态"类问题，先争取真凭证做控制变量，别在文档字面上反复猜。
  - 另修：`CollectionEditSheet` 异步 `collectionInfo` 回填曾无条件覆盖用户已填内容 → 加 `userEdited` 闸门，用户一动手就不回填。

## 七点十三、V187 · 第三方评估报告整改 + 在线喜欢本地化（2026-12-07）

- **在线歌曲喜欢=本地标识（用户拍板，铁律）**：用户明确「在线歌曲的喜欢/取消喜欢就跟本地歌曲一样，放进『我喜欢的歌曲』，是本地标识，不与 B站 做任何数据交互」。所以大播放页 `onOnlineLikeToggle` 必须走 `favoriteRepository.toggle(mediaId)`，**禁止调 `source.setLike`**（那是 B站 resource/deal → 取消喜欢回 -400「请求错误」）。红心态 `onlineLiked` 从本地 `favoriteIds` 读，**禁止从 `source.likeState` 读**。三处爱心（大播放页/通知栏/菜单）统一走本地库。举一反三：任何"本地标识"语义的交互都不得误接平台接口。
- **编辑态置灰不能用按压态素材**：`PlaylistRootPage` 编辑态「新建播放列表」背景原用 `list_item_pressed`（实测蓝色 94,136,235）→ 整行变蓝。用户选 A=白底+图标文字 alpha=0.35 置灰。置灰类一律白底/灰 disable 素材，禁止拿蓝色 pressed 素材当置灰。
- **日志降噪（护栏⑦延伸）**：`shouldCrossfade` 加 `logDecision` 开关，进度 ticker（250ms）传 false 只取结果不打点。教训：被高频调用的决策函数，打点必须可关，否则同一句刷屏占日志 58%、把真问题淹没。
- **大字体副标题**：`SmartisanLibraryComponents` 副标题补 `fillMaxWidth`+`Ellipsis`；标题跑马灯（R44「超宽滚动显示完整、不省略号」）是用户拍板设计，**不动**——报告建议的 Ellipsis 只用于副标题，别套到标题上。
- **第三方评估报告的甄别原则（A/B 包 2026-12-07）**：报告作者只测产品、不参与开发历程，所以「故意设计」项（竖屏锁定、跑马灯、i18n 中文、日志无上限、God Class/DI 等工程债）不必听；只听真·用户可见缺陷。报告实测行号准确、日志数据可复核（BassXfade 58% 我复核为 57.7%），是可信实证，但不是全部都要改——**逐条对照用户拍板，别照单全收**。
- **16:9 唱盘触摸全无反应（V187 待根治，用户给了日志仍未定位）**：用户实测 16:9 MI6 点贴纸/盘面/唱针/打碟全无反应、20:9 正常。查证：触摸判定核心 `PlaybackTurntableMath.kt` 两版本逐字相同、TouchShield 层级正常；给的真机日志导出时段 `playerState=1(IDLE)/mediaId=-` 没复现触摸、且触摸路径原本零打点。V187 只加 `DiscTouch` 打点（DOWN 的 size/位置/radius/模式 + TAP 切歌词触发），**待新包真机复测日志再定位，禁止凭猜改判定逻辑**。

## 项目锚点（改动前先对齐，防止重蹈覆辙）

- **莫奈取色**：开关现状见 `ColorThemeSettingsPage.kt` / `MonetStore.kt`（唯一真相源，勿凭记忆）。【2026-11-28 更正】背景莫奈化已与莫奈取色**完全独立**（主关不再自动关背景）；播放栏按钮莫奈化为独立开关；**「空白区统一加深」需背景莫奈化开启才能开**。禁止再引入 v13/v14 的「文字莫奈化」与语义角色 token（rememberMonetTextTint 等已删除）。
- **搜索放大镜**：不染色（恢复 v10 原样）。
- **新型 USB 独占引擎**：默认关，手动开启时弹风险提示。
- **USB 深水区（未闭环）**：#80 DSD 转 PCM、#81 设备释放/缓冲卡死、#83 音量 0 格回弹、#84 爆豆音。
- **当前版本**：以 `app/build.gradle.kts` 的 versionCode/versionName 与 `gradle.properties` 的 `music.buildLabel` 为准（勿在本文件写死版本号，会过期误导；2026-11-26 已删写死的"v15"）。
- **打包脚本**：`package_release.sh`；APK 用 apksigner 签名（SHA-256 以 8a78925f 开头）。

- **【2026-12-07·V178】网易云扫码接口：社区封装的路由名 ≠ 网易的 URL，必须实测。**
  - 错误做法：直接请求 `https://music.163.com/login/qr/key` 和 `/login/qr/check`（这两个是 NeteaseCloudMusicApi 的**路由名**），网易侧无此路径 → 302 跳登录页 → 真机拿到 HTML，日志报"网易返回了网页而非数据（风控拦截）"。改 UA/Cookie 治不好，因为路径就不对。
  - 实测可用（沙箱 curl 已验证）：取码 `POST https://music.163.com/api/login/qrcode/unikey`，body `type=1` → `200 {"code":200,"unikey":"..."}`（**unikey 在顶层**，不在 data 里）；轮询 `GET https://music.163.com/api/login/qrcode/client/login?key=<key>&type=1` → `{"code":801,"message":"等待扫码"}`，803 成功时顶层带 `cookie`。仍需桌面 UA + `Cookie: os=pc; appver=2.10.13`。
  - 通用纪律：接第三方接口前，**先在沙箱用 curl 实测路径/方法/返回结构**，别照抄社区文档里的封装名；返回字段在顶层还是 data 里也必须由实测确认。

- **【2026-12-07·V178】双语字幕标准**：同一时间戳的两条相邻歌词行 = 原文 + 译文。渲染必须**同一行块内两行**（原文在上，译文小一号、次要色、2dp 紧贴），译文与下一句之间才是正常行距；不能当两句独立歌词（中间隔着标准行距），更不能挤成一行。B站单条 cue 的 `content` 里可能自带 `\n`，解析时要按行拆开、每行打同一个时间戳（`BiliSource`），由 `PlaybackPanels.mergeBilingualLyricsLines` 合并渲染。

## 已确认的技术结论（联网搜索所得，别重复踩坑）

- **DSD 转 PCM 是业界标准软解**：DSD64 转 176.4kHz（或 88.2kHz），用 dsd2pcm 的 per-byte LUT decimation（BSD 协议，ffmpeg 同思路）；DSF 按 fmt chunk 的 bitsPerSample 判 LSB/MSB 位序，DFF 恒 MSB、逐字节交错；DSF 是 4096 字节/声道交错块。Media3/ExoPlayer 原生不支持 DSF/DFF，需自解码。
- **USB 音频走 isochronous（等时）传输**，Android 高层 UsbDeviceConnection 对 isochronous 端点支持弱；自研 UAC 直写必须处理 UAC2 的 feedback 端点，否则 underrun / 杂音。这是「新型 USB 独占引擎」深坑的根因。
- **underrun 与爆豆音是教科书对应关系**：缓冲欠载导致 PCM 波形时间轴跳变。启动爆音=相位未归零；暂停/恢复爆音=未写衰减波形；切歌爆音=stop 后未等 STOPPED 就建新 track。写线程需 THREAD_PRIORITY_URGENT_AUDIO，解码与写入解耦。

- **【2026-12-06 出包·V173】Release 资产上传**：本沙箱 ZeroProxy+污染 DNS，`uploads.github.com` **绝不能写 hosts**（140.82.116.3 返 301）；用 `curl --resolve uploads.github.com:443:20.205.243.161` 直连官方 IP 上传，api.github.com 保留 140.82.112.6。gh 2.103.3 在代理下把上传 host 改写 github.com 会 404，绕开 gh 用 curl。资产纯英文名。Git Data API 同步必须含 `git ls-files --others --exclude-standard`（新增文件），推完逐文件 SHA 比对。完整可复制手册见资料中心 `④给开发者看-技术文档/GitHub同步排障-本环境可复制经验.md`。
- **【2026-12-06 用户质问·最高优先】"同步 GitHub"连续多轮出问题，根因是执行纪律不是技术**：①出包同步前**先做环境自检**（grep hosts + curl 测 api/uploads 域名），别等失败再查；②GitHub 失败**先分清 api/uploads/github.com 三个域名各自职责**再动手，禁止盲目换命令重试（护栏⑨：同路 2 次立即换路）；③用户问"是不是搞定了"必须**从产物和远端实测回答**（APK digest/ZIP 内 digest/APK 内资源名/dev_stats 版本/四仓库 HEAD），不许凭"我记得做了"报完成；④**每次开工前做记忆唤醒测试**——本文件九节写了但 V173 出包时没做，直接导致漏推未跟踪文件、又在 GitHub 栽跟头。规则存在≠执行，唤醒测试是强制动作。