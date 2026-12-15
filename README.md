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
    │  impl.ir.IrVerifier.check(module)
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
| `impl.ir` | `IrBuilder`、`IrRewriter`、`IrVerifier` | 模型与修改工具。对象标识值和块，指令不存 LLVM 文本 |
| `impl.opt` | `boolean PassManager.run(IrModule module)` | 按顺序原地修改，返回本轮是否有修改。启用前后不改变程序的可观察行为 |
| `impl.llvm` | `String LlvmPrinter.print(IrModule module)` | 只读遍历。负责类型、符号、指令和终结指令的文本输出 |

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
| `IrVerifier` | check(module) 检查基本块、局部定义和块内使用顺序、跳转、调用、GEP 索引和 phi；完整支配关系与 LLVM 类型合法性仍交给 LLVM 验证 |

1. 名称内部不带 `%` 或 `@`。用 Local 对象作键，不要用打印出来的临时变量名。参数和指令结果共享函数内命名空间。
2. `body()` 是只读视图，终结指令单独存储。遍历时要覆盖二者。修改指令数量时可逆序删除或先收集修改计划。
3. 指令是不可变 record。替换使用点保留结果和块引用。调用 `IrRewriter.replaceAllUses(f, oldLocal, replacement)` 前要确认类型、等价性和支配关系，替换后按需删除旧指令。批量替换用 `replaceUses`，映射值先化为最终替代值。
4. 新 phi 插在块首，按直接前驱给出 `Incoming(value, from)`。修改跳转或删除块后同步修复 phi。两条边落到同一块时统一成 Br。
5. `ControlFlowGraph.ANALYSIS.analyze(f)` 提供 predecessors、successors 和 isReachable。`DefUse.ANALYSIS.analyze(f)` 提供 definition 和 uses，后者按操作数位置计数。结果是快照，修改函数后重新分析。

## 2. 接入优化

默认顺序为 `Mem2Reg → ConstantFold → ConstantPropagation → SimplifyCFG → DeadCodeElimination → Inline`。初始版本仅接通六个算法入口，均返回 false，保留无优化基线。每个 Pass 独立一个文件。

- 函数级实现 `FunctionPass.runOnFunction(IrFunction)`，框架自动跳过外部声明。
- 跨函数实现 `Pass.run(IrModule)`，可用于函数内联。只在实际改动时返回 true。管理器先检查输入，再检查每一个返回 true 的 Pass 的输出。
- 新分析实现 `Analysis<T>.analyze(IrFunction)`。分析本身不修改 IR。
- 无优化基线用 `new PassManager(List.of())`，单独验证某项用 `new PassManager(List.of(new Mem2Reg()))`。默认顺序集中在 PassManager 无参构造函数。

## 3. 构建和验收

在 Debian 项目根目录执行，需要 JDK 17+、Python 3、LLVM 19、Make 和项目内的 ANTLR JAR。

```bash
export ANTLR_JAR="$PWD/libs/antlr-4.13.2-complete.jar"
make test
make ir SOURCE=examples/sample.spl
make run SOURCE=examples/sample.spl STDIN=examples/sample.stdin
```

`make test` 会重新生成 ANTLR 源码、编译 Java、检查用例格式，并通过 `opt-19 -passes=verify` 和 `clang-19 -O0` 验证公开程序。输入 `1000000 7` 时应输出 `52386`。完成构建后可用 `python3 scripts/local_test.py --rounds 20` 复测本机性能。

执行 `make handin` 生成 submission.zip。打包只包含 Splc.g4 与 src/main/java/impl 下的 Java 源文件。需要验证安装流程时请使用独立的项目副本，安装脚本会重建该副本的 impl 目录。
