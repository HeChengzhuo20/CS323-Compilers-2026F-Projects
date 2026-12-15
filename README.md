# CS323 Project 6 · 编译器架构

固定入口为 `new impl.IRGenerator().generate(Splc.ProgramContext)`，返回完整的 LLVM IR 文本。每次调用创建独立模块，不跨程序复用符号或临时值。

```text
Parse Tree
    │  impl.build.BuildPipeline.build(program)
    │  DeclarationEmitter / FunctionEmitter / StatementEmitter / ExpressionEmitter
    │  impl.ir.IrBuilder
    ▼
IrModule ──► IrFunction ──► IrBasicBlock ──► body + terminator
    │  impl.opt.PassManager.run(module)
    │  impl.verify.IrVerifier.check(module)
    ▼
IrModule
    │  impl.llvm.LlvmPrinter.print(module)
    ▼
LLVM IR
```

## 1. 接口与分工

| 包 | 对外接口 | 约定 |
|---|---|---|
| `impl.build` | `IrModule BuildPipeline.build(Splc.ProgramContext program)` | 每次新建 CodegenContext。先注册声明和函数签名，再遍历函数体 |
| `impl.ir` | `IrBuilder`、`IrRewriter`、`IrCloner` | 模型与修改工具。对象标识值和块，指令不存 LLVM 文本 |
| `impl.analysis` | `Analysis<T>`、`ControlFlowGraph`、`DominatorTree`、`DefUse`、`LoopInfo` | 只读分析，返回当前函数的快照 |
| `impl.verify` | `IrVerifier.check(module)` | 检查结构、类型和 SSA 支配关系。Phi 的使用点位于相应前驱的末尾 |
| `impl.opt` | `boolean PassManager.run(IrModule module)` | 按顺序原地修改，返回本轮是否有修改。启用前后不改变程序的可观察行为 |
| `impl.llvm` | `String LlvmPrinter.print(IrModule module)` | 只读遍历。负责类型、符号、指令和终结指令的文本输出 |

项目内部依赖按 `opt → verify → analysis → ir` 分层，允许直接引用更低层的接口。`ir` 不依赖其他项目包。构建层和输出层直接使用 IR 模型。新增 Pass 时从 `impl.analysis` 导入分析类，从 `impl.verify` 导入验证器。

### 构建层

- `CodegenContext` 管理模块和当前函数的构造器，`Symbols` 管理词法作用域、函数签名和结构体定义。声明和调用共享同一个 IrFunction 对象。
- `DeclarationEmitter.struct/globalVar` 登记结构体和全局变量。`FunctionEmitter.declare/begin/finish` 建签名、建入口、处理形参和必要的默认返回。
- `StatementEmitter.block/localVar/ifStmt/whileStmt/returnStmt/expressionStmt` 负责语句和控制流。两个分支都返回时不建空的汇合块。
- `ExpressionEmitter.value(e)` 生成右值。`address(e)` 返回含源类型和指针的 Address。`condition(e,yes,no)` 递归处理短路并终结当前路径。比较作为条件时直接使用 i1，作为整数时转为 i32。
- 数组形参保留源数组类型，IR 中按 ptr 传递。结构体和标量按值传递。局部变量的 alloca 放 entry，初始值在原声明处求值。

### IR 层

| 对象 | 主要操作 |
|---|---|
| `IrModule` | structs、globals、functions、addStruct、addGlobal、addFunction |
| `IrFunction` | external、returnType、parameters、entry、blocks、fresh、addBlock、removeBlock |
| `IrBasicBlock` | body、terminator、successors、isTerminated、insert、insertPhi、replace、remove、setTerminator |
| `IrBuilder` | allocaInEntry、load、store、binary、icmp、cast、call、gep、phi、newBlock、start、br、condBr、ret |
| `IrValue` | Local、Global、IntConstant、Zero，静态方法 i1、i32、i64、zero |
| `IrInstruction` | Alloca、Load、Store、Binary、Compare、Cast、Call、Gep、Phi、Br、CondBr、Ret |
| `IrRewriter` | operands、rewrite、replaceAllUses、replaceUses |
| `IrCloner` | cloneBody、cloneRegion，返回新旧块和值的映射 |

1. 名称内部不带 `%` 或 `@`。用 Local 对象作键，不要用打印出来的临时变量名。参数和指令结果共享函数内命名空间。
2. `body()` 是只读视图，终结指令单独存储。遍历时要覆盖二者。修改指令数量时可逆序删除或先收集修改计划。
3. 指令是不可变 record。替换使用点保留结果和块引用。调用 `IrRewriter.replaceAllUses(f, oldLocal, replacement)` 前要确认类型、等价性和支配关系，替换后按需删除旧指令。批量替换用 `replaceUses`，映射值先化为最终替代值。
4. 新 phi 插在块首，按直接前驱给出 `Incoming(value, from)`。修改跳转或删除块后同步修复 phi。两条边落到同一块时统一成 Br。
5. `ControlFlowGraph.ANALYSIS.analyze(f)` 提供 predecessors、successors 和 isReachable。`DefUse.ANALYSIS.analyze(f)` 提供 definition 和 uses，后者按操作数位置计数。结果是快照，修改函数后重新分析。

## 2. 接入优化

### 调度

```text
输入验证 → Mem2Reg → Inline → 仅当 Inline 有改动时再执行 Mem2Reg
        → [ConstantFold → ConstantPropagation → SimplifyCFG → DeadCodeElimination]
          整轮无改动即停止，最多 6 轮
```

六个优化 Pass 当前均保留空实现。默认调度由 `PassManager` 统一配置，`phases()` 查看各阶段及执行条件，`passes()` 查看展开后的静态列表。用 `Phase.once(...)` 安排单次执行，`Phase.afterChange(...)` 依赖紧邻前一阶段是否修改过 IR，`Phase.repeat(limit, ...)` 限制迭代轮数。后续可在清理阶段之后单独安排循环优化，再跑一组清理。

- 函数级实现 `FunctionPass.runOnFunction(IrFunction)`，框架自动跳过外部声明。
- 跨函数实现 `Pass.run(IrModule)`，可用于函数内联。只在实际改动时返回 true。管理器先检查输入，再检查每一个返回 true 的 Pass 的输出。
- 新分析实现 `Analysis<T>.analyze(IrFunction)`。分析本身不修改 IR。
- 无优化基线用 `new PassManager(List.of())`，单独验证某项用 `new PassManager(List.of(new Mem2Reg()))`。默认顺序集中在 PassManager 无参构造函数。

### 共享分析与改写接口

| 使用场景 | 入口 | 约定 |
|---|---|---|
| Mem2Reg 放置 phi 和重命名 | `DominatorTree.ANALYSIS.analyze(f)` | `frontier(b)` 按需计算支配边界，`children(b)` 遍历支配树。入口和不可达块的 `idom(b)` 为空 |
| 常量传播、死代码删除 | `DefUse.ANALYSIS.analyze(f)`、`IrRewriter.replaceUses` | 替换后重建使用关系。删除指令前还需检查副作用 |
| SimplifyCFG | `CfgEditor.redirectEdge`、`mergeBlocks`、`removeUnreachableBlocks`、`simplifyPhi` | 新边按目标 phi 结果传入值映射。已有边保留原值。会清空 phi 的重定向会被拒绝 |
| 内联 | `CfgEditor.splitBlock`、`IrCloner.cloneBody(callee, caller, args)` | 按形参顺序传实参。调用方连接新入口，把各个返回点接到续接块，并合并返回值 |
| 循环分析与展开 | `LoopInfo.ANALYSIS.analyze(f)`、`IrCloner.cloneRegion(blocks)` | 只识别自然循环，内层优先。同一循环头的回边合并。克隆保留区域外引用，调用方重接边并修复边界 phi |

`LoopInfo` 按可达路径识别 preheader。不可达前驱仍保留在 CFG 和 phi 中。循环变换若要求唯一的实际外部前驱，先用 `CfgEditor.removeUnreachableBlocks(f)` 清理不可达块，再重新分析。Pass 的返回值要计入清理产生的改动。

同一次分析共享快照，避免重复建图。

```java
var dom = DominatorTree.ANALYSIS.analyze(f);
var cfg = dom.cfg();
var loops = new LoopInfo(dom).loops();
```

修改控制流后重新构建 CFG、支配树和循环信息。修改操作数或定义后重新构建 DefUse。CFG 工具负责维护相邻块的 phi 前驱，调用方负责新值的语义和支配关系。克隆过程中允许存在尚未接好的边，Pass 返回前必须恢复完整 IR。

## 3. 构建和验收

在 Debian 项目根目录执行，需要 JDK 17+、Python 3、LLVM 19、Make 和项目内的 ANTLR JAR。

```bash
bash scripts/check-all.sh
```

脚本依次运行课程 `make test`、JDK `jdeps` 包依赖检查、`ArchitectureTest` 和 LLVM IR 验证。任一检查失败就返回非零状态。默认使用仓库内的 ANTLR JAR，可通过环境变量 `ANTLR_JAR` 指定其他路径。

单独查看样例 IR 和运行结果时使用以下命令。

```bash
export ANTLR_JAR="$PWD/libs/antlr-4.13.2-complete.jar"
make ir SOURCE=examples/sample.spl
make run SOURCE=examples/sample.spl STDIN=examples/sample.stdin
```

`make test` 会重新生成 ANTLR 源码、编译 Java、检查用例格式，并通过 `opt-19 -passes=verify` 和 `clang-19 -O0` 验证公开程序。输入 `1000000 7` 时应输出 `52386`。完成构建后可用 `python3 scripts/local_test.py --rounds 20` 复测本机性能。

执行 `make handin` 生成 submission.zip。打包只包含 Splc.g4 与 src/main/java/impl 下的 Java 源文件。需要验证安装流程时请使用独立的项目副本，安装脚本会重建该副本的 impl 目录。
