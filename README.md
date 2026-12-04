# RMCS 自动测阻机控制系统

> RMCS（Resistance Measuring & Control System）——面向工业现场电阻测量与设备控制的上位机软件。
> 通过 **西门子 S7-1200 PLC** 获取当前测点坐标与产品信息，驱动 **HIOKI 电阻计**完成阻值采集，
> 在可视化作业矩阵上实时展示，并把每条记录写入数据履历、支持导出 CSV 与查询。

- **当前版本**：1.0.0（构建标记 BUILD_TAG 由 `pom.xml` 版本号 + 构建日期自动生成，格式 `版本号-日期`，如 `1.0.0-20260928`，无需手动维护）
- **运行平台**：Windows 10 / 11（64 位，绿色版无需额外安装 JDK）
- **开发语言**：Java 17 + JavaFX 17
- **构建工具**：Maven 3.x
- **打包工具**：JDK 17 自带 `jpackage`

---

## 一、核心业务逻辑（必读）

RMCS 的核心是一条 **「PLC 定位 → 电阻计测值 → 上位机展示/记录 → 回写完成」** 的闭环数据流。
所有 PLC 相关逻辑都遵循一个前提：**PLC 未连接时（含未初始化）一律不执行任何 PLC 读写**，并在日志报错。

### 1.1 总体数据流

```
            ┌─────────────── S7-1200 PLC ───────────────┐
            │  DB36 (PLC→上位机): 测点坐标/产品名/更新标志  │
            │  DB37 (上位机→PLC): 启动/停止/复位/完成回写   │
            └───────────────┬───────────────┬────────────┘
                 ① 轮询读取 │               │ ③ 回写完成 DB37.DBW0=1
                            ▼               ▼
   HIOKI 电阻计 ──② 测值 ──►  MainController.onPlcData()
   (串口 COM)                  │
                               ├─► 自动切换 Y1/Y2 Tab
                               ├─► 新循环起点清空作业表单
                               ├─► 生成 MatrixCell 写入作业矩阵
                               └─► 生成 InspectionRecord 写入数据履历
```

- **位置来源 = PLC**：每次 DB36「数据更新标志」变化，PLC 告诉上位机「当前测点是 哪一侧 / 第几列 / 左还是右 / 第几行」。
- **数值来源 = 电阻计**：上位机只缓存「最近一次有效阻值」，真正落库动作由 PLC 的更新事件触发（保证位置与数值一一对应）。
- **回写完成**：每收到一个测点，立即把 `DB37.DBW0=1` 写回 PLC；PLC 收到后清零并下发下一个测点——**这一步必须执行，否则 PLC 会停在当前测点不再推进**。

### 1.2 PLC 通讯（S7-1200）

| 项目 | 默认 | 说明 |
|---|---|---|
| 协议 | S7（ISO-on-TCP / RFC1006） | 端口默认 `102` |
| IP / 端口 | `192.168.0.8` / `102` | 可在「参数设定」修改 |
| Rack / Slot | `0` / `1` | S7-1200 不同固件用 0 或 1，握手失败会**自动切换 0↔1 再试一次** |
| 型号 | S7-1200 | 需在 TIA 中勾选「允许 PUT/GET 通信访问」、DB 块取消「优化的块访问」 |

**数据区（DB）映射**（均可在「参数设定」中覆盖）：

- **DB36（PLC → 上位机，读）**
  | 偏移 | 字段 | 含义 |
  |---|---|---|
  | 0 | heartbeat | 心跳字 |
  | 2 | name | 产品名（S7 STRING，最大 `256` 字节） |
  | 258 | updateFlag | **数据更新标志**：值变化时视为一个新测点就绪 |
  | 260 | side | 左/右标识，`1=左` `2=右` |
  | 262 | row | 行号 `1..15` |
  | 264 | col | 列号（第一列/第二列） |
  | 266 | yCode | 侧别，`1=Y1` `2=Y2` |

- **DB37（上位机 → PLC，写 16 位字）**
  | 偏移 | 字段 | 含义 |
  |---|---|---|
  | 0 | ack | **完成回写**：每测点写 `1`，PLC 收到后推进下一点 |
  | 2 | stop | 设备停止 |
  | 4 | reset | 系统复位 |
  | 6 | masterStart | 总启动（设备启动按钮） |
  | 8 | startY1 | Y1 侧启动 |
  | 10 | startY2 | Y2 侧启动 |

**连接健壮性**：
1. 连接前先用 TCP Socket 探测 `IP:端口` 是否可达（超时 3s），结果打印到日志，便于区分「网络不通」还是「S7 握手失败」。
2. S7 握手按 `Rack/Slot` 参与 COTP TSAP 计算；`Slot` 失败自动切换 `0↔1` 重试。
3. 连续 3 次读失败判定断线，进入**每 5 秒自动重连**；底部状态栏点击「PLC 通讯」也可手动重连。
4. **离线模拟（mock）模式**：勾选 `PLC 离线模拟` 后不连真实 PLC，由内部调度器按 `Y1/Y2 × 列 × 左/右 × 行` 顺序轮转模拟测点，用于无硬件环境下验证界面与数据链路。

### 1.3 电阻计采集（HIOKI）

- 通过串口（默认 `COM4` / `9600bps`，8-N-1）与 HIOKI 电阻计通信。
- 测量指令：`:MEASure:RESistance?\r\n`，仪器返回科学计数法字符串（如 `+1.2345E+03`，单位 Ω）。
- 后台单线程（`rmcs-meter`）执行串口 I/O，保证同一时刻只有一个事务；连接成功后先查一次，再按「采样间隔」定时轮询（默认 `60000ms`）。
- 仅缓存**最近一次有效读数**，真正写履历由 PLC 更新事件触发。
- 断线时每 15 秒自动重连（手动模式下不自动重连）；底部状态栏点击「电阻计(COMx)」可手动重连。

### 1.4 执行作业矩阵（可视化核心）

- 采用 **Y1 / Y2 两个页签（Tab）**，每个 Tab 是一张单侧作业卡片，卡片标题处放该侧的「▶ Y1 开始 / ▶ Y2 开始」绿色按钮与「测量中」徽章。
- 矩阵固定 **15 行 × 2 列**：第一列、第二列，每列又拆成「左 / 右」两个子列，共 4 个数据子列；行号固定在左侧。
- 行高全部按百分比划分（`fitToHeight`），**15 行无滚动完整显示**，避免截断。
- 单元格显示阻值；合格为绿色、超差为红色、测量中为「· · ·」、未测为「---」。
- **新循环起点**：当 PLC 上报「第 1 行 · 第 1 列 · 左」时，自动清空作业表单（数据履历保留，可查历史）。
- **Y1 / Y2 互相独立**：点哪侧的「开始」，只有那侧显示「测量中」并下发对应启动信号，另一侧不受影响（由各自独立运行标志控制）。

### 1.5 数据履历与导出

- 每次有效测点生成一条 `InspectionRecord`（时间 / Y1·Y2 / 列 / 行 / 左·右 / 产品名 / 实测值 / 标准值 / 合格判定）。
- **双写**：除实时显示外，**每条测点与每条日志都会落库到嵌入式 SQLite 数据库**（`data/rmcs.db`），程序重启不丢失；实时表格仅保留最近 200 条用于即时展示。
- 「履历查询」弹窗支持按**日期区间 / 侧别(Y1·Y2) / 判定 / 关键字**从数据库检索历史；导出时选择**工艺**（原始阻值 / 5IR试验后 / 100cycle后 / 500cycle后）与**模板**（错孔 / 错孔与叠孔），填写物资编码（6位）、流水号（3位）、周期号（4位）。
- 按模板导出固定写入 `data/exports/`，文件名由物资编码/流水号/周期号组成；若同一批次已导出过，则续写该文件对应工艺的绿色数据区（pnl 号保留为空供 Excel 中手填），否则新建文件。
- 右面板「导出数据」按钮同样从数据库读取全量历史导出（CSV，`UTF-8 + BOM`，Excel 直接可读）。

### 1.8 数据持久化与留存（SQLite）

RMCS 采用**嵌入式 SQLite**（单文件 `data/rmcs.db`，随绿色 exe 一起拷贝即带数据，**无需安装任何数据库服务**），用于保存检测履历与系统运行日志。

- **数据库位置**：运行目录下的 `data/rmcs.db`；首次启动自动建库、建表与索引。
- **数据表**
  - `inspection_records`：检测履历（id / side / col / lr / row / product_name / measured / standard / result / time）。
  - `system_logs`：系统运行日志（id / type / message / time）。
  - `process_records`：工艺录入（id / process_name / process_address / created_at / creator_name / creator_account / creator_role / template_file，不参与自动清理）。
- **留存策略**（在 `SystemConfig` 中配置，启动自动清理过期数据）
  - `logRetentionDays`（默认 **7**）：系统日志**至少保留一周**，满足历史追溯要求。
  - `historyRetentionDays`（默认 **90**）：检测履历保留 90 天。
- **写入优化**：落库动作由后台单线程队列异步执行，不阻塞 UI；查询操作同步执行，保证读写不穿插。
- **查询窗口**：履历查询 / 日志查询默认展示最近 7 天，可按日期区间回溯任意历史；均支持导出 Excel。

### 1.6 设备控制

| 操作 | 说明 | 下发的 PLC 信号 |
|---|---|---|
| 设备启动 | 总启动，置设备为运行模式 | `DB37.DBW6 = 1` |
| Y1 开始 | 仅启动 Y1 侧（按钮在作业卡片上，绿色） | `DB37.DBW8 = 1` |
| Y2 开始 | 仅启动 Y2 侧（按钮在作业卡片上，绿色） | `DB37.DBW10 = 1` |
| 停止 | 停止两侧，清除运行标志 | `DB37.DBW2 = 1` |
| 复位 | 清零计数器、清空表单与履历、重置产品名 | `DB37.DBW4 = 1` |
| 单次获取 | 手动触发一次电阻计采集（手动模式用） | — |

### 1.7 日志分类

系统日志按类别着色，便于快速定位问题：

| 类别 | 用途 |
|---|---|
| INFO | 常规信息 |
| SYSTEM | 系统/操作员动作（登录、参数保存、清零等） |
| PLC | PLC 连接/握手/读写/重连 |
| COM | 电阻计串口通讯 |
| SUCCESS | 合格记录 |
| WARNING | 超差 / 读数缺失 / 参数变更提示 |
| ERROR | 连接失败 / 位置越界 / 未连接时下发控制信号被拦截 |

> 位置越界保护：若 PLC 上报的列号超出表单范围（默认仅 2 列），该点仍记入履历但界面报警，避免数据「静默丢失」。

---

## 二、功能清单

| 模块 | 功能 | 说明 |
|---|---|---|
| **登录** | 用户登录 | 默认账号 `admin / 123456`，窗口按屏幕可视区域自适应 |
| **顶部状态栏** | 模式 / 当前用户 / 全屏 / 退出 | 全屏按钮或 `F11`；电源键二次确认；支持自动/手动采集模式切换 |
| **执行作业** | Y1/Y2 双 Tab 作业矩阵 | 每侧 15 行 × 2 列（左/右），实时阻值 + 合格/超差着色；卡片标题含绿色「开始」按钮与「测量中」徽章 |
| **数据履历** | 单侧履历 + 合并总表 | 字段：时间 / 侧别 / 列 / 行 / 左·右 / 产品名 / 实测 / 标准 / 判定 |
| **系统日志** | 分类日志面板 | 7 类日志（见 1.7），界面占用面积已压缩，共享同一份日志列表 |
| **参数设定** | 标准值 + DB/偏移/PLC/串口 全配置 | 编辑测定标准、PLC 型号(S7-1200)、IP/端口/Rack/Slot、所有 DB 偏移、串口与采样间隔；保存后自动重连变化的设备 |
| **运行状况** | 完成数 / 状态 / 运行时长 | 「清零」按钮重置统计；实时刷新 |
| **人员操作** | 启动 / Y1开始 / Y2开始 / 停止 / 复位 / 单次获取 | 右侧面板大按钮，Y1/Y2 启动独立 |
| **履历查询** | 合并总表弹窗 | 支持清空 |
| **日志查询** | 系统日志面板入口（可搜索、清空） | 内容自动换行 + 悬浮完整提示 |
| **工艺录入** | 工艺名称/工艺地址录入弹窗 | 选择一个点/两个点/三个点模板绑定；自动记录创建时间与创建人，落库 `process_records`（模板导出已改由查询窗内的工艺/模板下拉选择） |
| **导出数据** | 履历 → CSV | UTF-8 + BOM，文件名带时间戳 |
| **按模板导出** | 履历查询 → Excel | 按物资编码/流水号/周期号自动续写或新建 `data/exports/*.xlsx`；工艺决定绿色列，模板决定错孔/叠孔分组 |
| **底部状态栏** | PLC 通讯 / 电阻计通讯 / 版本 / 日期 | 点击「PLC 通讯」或「电阻计」状态可手动重连 |

---

## 三、技术方案与架构

### 3.1 技术栈

| 类别 | 选型 | 用途 |
|---|---|---|
| JDK | Java 17 | 编译 + 运行时 + `jpackage` |
| GUI | JavaFX 17 | 桌面 UI |
| 样式 | JavaFX CSS | 主题与控件美化（深色 `root-dark` / 明亮 `root-light`） |
| PLC 通讯 | `s7connector` 2.x | S7-1200/1500 S7 协议（ISO-on-TCP 端口 102） |
| 串口 | `jSerialComm` | HIOKI 电阻计串口通讯 |
| 构建 | Maven 3.x | 依赖管理、编译、测试 |
| 单包 | `maven-shade-plugin` | fat-jar |
| 桌面打包 | `jpackage` | Windows `.exe`（绿色版 / 安装包） |

### 3.2 模块结构

```
src/main/java/com/rmcs/
├── App.java                  # 登录 → 主控台 流程、窗口自适应、主题
├── Launcher.java             # jpackage 入口壳
├── controller/
│   ├── LoginController.java
│   ├── MainController.java   # 主控台聚合：设备服务 + 各面板 + 业务逻辑核心
│   ├── HeaderController.java / FooterBarController.java
│   ├── RightPanelController.java      # 运行状况 + 人员操作 + 参数入口
│   ├── WorkMatrixSideController.java  # 单侧 15×2 作业矩阵（Y1/Y2 各一）
│   ├── DataHistorySideController.java # 单侧数据履历
│   ├── ActionLogController.java       # 系统日志面板
│   ├── StandardConfigController.java  # 参数设定（DB/偏移/PLC/串口）
│   ├── HistoryQueryController.java / LogQueryController.java
│   └── ...
├── plc/
│   ├── PlcService.java       # S7 通讯：探测 / 握手 / 轮询 / 重连 / mock
│   ├── PlcData.java          # 解析后的测点数据
│   └── PlcListener.java      # 回调接口
├── device/
│   ├── HiokiResistanceMeter.java  # 串口电阻计驱动
│   └── MeterService.java          # 电阻计后台轮询服务
├── model/                    # SystemConfig / WorkPos / InspectionRecord / ProductionStatus / LogEntry ...
└── util/ThemeStyler.java     # 主题着色（模态窗跟随主窗口）
```

### 3.3 运行架构

```
RMCS.exe ──► Launcher ──► App.launch
                          │
              ┌───────────┴───────────┐
              ▼                       ▼
          login.fxml             main.fxml
          LoginController  ──登录──►  MainController
                                      │
        ┌─────────────┬──────────────┼──────────────┬──────────────┐
        ▼             ▼              ▼              ▼              ▼
   Y1/Y2 作业矩阵  数据履历      系统日志      右侧控制面板    底部状态栏
   (TabPane)      (TableView)   (ActionLog)   (运行/操作)    (通讯状态)
        │
        ├── PlcService（S7）：轮询 DB36，更新标志变化 → 回调
        └── MeterService（串口）：定时采阻值 → 缓存最近读数
```

- **视图与逻辑分离**：FXML 绑定 `*Controller`（`Initializable`），`@FXML` 注入控件，事件 `onAction=#xxx`。
- **主线程安全**：PLC / 串口回调在后台线程，统一通过 `Platform.runLater` 回到 JavaFX 应用线程更新 UI。
- **布局策略**：登录后窗口最大化并自适应；右面板宽度按主体比例显式钉死，工作区宽度反向计算，规避 HBox 自适应的偶发截断；首帧还会做溢出自检与自动校正。
- **主题**：CSS 类 `root-dark` / `root-light` 切换；模态窗跟随主窗口主题。
- **资源字符集**：全部 UTF-8；CSV 写 `U+FEFF` BOM。

### 3.4 关键依赖版本

```xml
<javafx.version>17.0.2</javafx.version>
<maven.compiler.source>17</maven.compiler.source>
<maven-compiler-plugin>3.13.0</maven-compiler-plugin>
<maven-shade-plugin>3.5.1</maven-shade-plugin>
<javafx-maven-plugin>0.0.8</javafx-maven-plugin>
<!-- PLC 通讯 -->
<dependency> com.github.s7connector:s7connector:2.1 </dependency>
<!-- 串口 -->
<dependency> com.fazecast:jSerialComm:2.9.3 </dependency>
<!-- 嵌入式数据库（履历/日志持久化） -->
<dependency> org.xerial:sqlite-jdbc:3.46.1.0 </dependency>
<!-- Excel 导出 -->
<dependency> org.apache.poi:poi-ooxml:5.2.5 </dependency>
```

---

## 四、参数设定（DB / 偏移 / 通讯）

「参数设定」弹窗可编辑：

- **测定标准**：标准值 + 上偏差 + 下偏差（界面实时显示合格区间 `标准±下 ~ 标准+上`）。
- **PLC**：型号（S7-1200）、IP、端口、Rack、Slot、产品名长度、轮询周期(ms)、离线模拟开关。
- **DB 偏移（数据区 DB36）**：心跳、产品名、更新标志、左/右、行、列、Y1/Y2 编码。
- **DB 偏移（控制区 DB37）**：完成回写、停止、复位、总启动、Y1 启动、Y2 启动。
- **串口**：COM 口、波特率；采样间隔（ms，≥200）。

保存时校验数值合法性；串口或 PLC 参数变化会分别**自动重连对应设备**使新配置生效。

---

## 五、打包与发布

### 5.1 前置条件

| 工具 | 版本 | 用途 |
|---|---|---|
| JDK | 17 或更高 | 编译 + `jpackage` |
| Maven | 3.6+ | 构建 / shade |
| WiX Toolset | 3.0+（可选） | 仅生成 `.exe` 安装包时需要 |

### 5.2 一键打包（推荐）

仓库根目录提供 `build-exe.ps1`，自动检测 JDK / Maven 并依次执行：

```powershell
# 完整打包：绿色版 + 安装包（需 WiX）
powershell -ExecutionPolicy Bypass -File .\build-exe.ps1

# 仅打包绿色版目录（推荐日常迭代）
powershell -ExecutionPolicy Bypass -File .\build-exe.ps1 -SkipInstaller
```

执行流程：

1. `[1/3] mvn clean package` — 编译 + shade 成 `target\dist\RMCS.jar`
2. `[2/3] jpackage --type app-image` — 生成绿色版目录 `target\package\RMCS\`
3. `[3/3] jpackage --type exe` —（可选）生成安装包 `target\package\RMCS-1.0.0.exe`

产物清单（绿色版）：

```
target\package\RMCS\
├── RMCS.exe          # 主程序
├── RMCS.ico          # 图标
├── app\              # fat-jar 及运行时依赖
└── runtime\          # JDK 17 精简运行时
```

> 注：执行 `build-exe.ps1` 前请确保旧 `RMCS.exe` 已关闭，否则 `mvn clean` 无法删除被占用的 `target/package` 目录。

### 5.3 发布与分发

| 分发形态 | 路径 | 适用场景 |
|---|---|---|
| **绿色版** | 整个 `target\package\RMCS\` 文件夹 | U 盘拷贝、临时产线机、内网共享 |
| **安装包** | `target\package\RMCS-1.0.0.exe` | 正式部署到工控机（含开始菜单 / 桌面快捷方式） |

发布检查清单：

1. 双击 `RMCS.exe` 能正常弹出登录窗口。
2. 默认账号 `admin / 123456` 可登录，登录后主控台最大化自适应。
3. 执行作业矩阵 15 行完整显示；Y1/Y2 两 Tab 各自「开始」按钮独立。
4. 点击「导出数据」可保存 CSV，Excel 打开无乱码。
5. 全屏按钮 / `F11` 能正常切换。

---

## 六、目录约定与命名规范

- Java 包：`com.rmcs.*`
- 视图：`*.fxml` 与对应 `*Controller.java` 同包，前缀名一致。
- 样式：所有样式集中在 `resources\css\`（`login.css` / `main.css`）。
- 日志：界面层日志通过 `appendLog(LogType, msg)` 写入「系统日志」面板（见 1.7）。

## 七、许可与版本

当前版本 **1.0.0**。未经授权，请勿用于商业用途。

— END —
