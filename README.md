# CS323 Project 5 — SPL → LLVM IR（Student Starter v9）

本项目根据 SPL 源程序生成 LLVM IR，通过 LLVM Verifier、Clang 和固定 Runtime 运行，并按照可执行程序的实际输出评分。**评测不要求生成与教师相同的 IR 文本，也不强制使用指定的 IR Builder。**

## 学生可修改的文件

- `Splc.g4`：可修改 Parser 规则的组织形式、为 Alternative 添加 `#Label`、为运算符添加 `op=`；不得改变 SPL 语言定义、优先级、结合性或 token 规则，保留 `grammar Splc` 与 `program` 入口。
- `src/main/java/impl/**/*.java`：自行实现 `IRGenerator` 和可选辅助类。必须保留 `new IRGenerator().generate(Splc.ProgramContext) -> String` 接口。

`SplLexer.g4`、`Main.java`、Runtime、Makefile、OJ 安装脚本均为固定 Framework；不属于提交内容。推荐使用 Week 11 所学的 ANTLR Visitor，Starter 默认的 `StringBuilder` 可删除或更换。

## 项目结构

```text
Splc.g4                         可修改 Parser Grammar
SplLexer.g4                     固定 Lexer
src/main/java/impl/IRGenerator.java   学生代码生成器
src/main/java/Main.java         固定编译与评测入口
runtime/runtime.c               固定 read/write/pow 与 C main 调用 SPL main0
examples/                       5 个最小 SPL + stdin + stdout 例子
testcases/project5/in/          3 个公开正式测试输入文件
testcases/project5/out/         3 个公开预期输出文件
docs/project5(Chinese).pdf  课程 Project 说明
Makefile                        本地构建、测试、提交
```

## 编译流程与模块分工

`Main.translate` 用 ANTLR 将 SPL 源码解析成 `Splc.ProgramContext`，交给 `IRGenerator.generate`。生成器按源码顺序访问声明和函数体，返回一个 LLVM IR 模块。执行程序时，框架先用 `opt-19` 验证 IR，再用 `clang-19` 将它与 `runtime/runtime.c` 链接。运行时的 C 入口调用 SPL 的 `main0()`，并提供 `read`、`write` 和整数幂运算。

| 模块 | 在生成过程中负责什么 |
| --- | --- |
| `IRGenerator` | 初始化运行时函数签名和全局作用域，按语法树节点把声明、函数体和表达式分派给对应模块。 |
| `DeclarationEmitter`、`FunctionEmitter` | 前者登记结构体字段和全局变量；后者先登记函数签名，再绑定形参、生成函数体，使函数体内可以解析自身的名字。 |
| `StatementEmitter` | 进入和退出嵌套作用域，为局部变量分配存储，并在声明出现的位置生成初始化代码。 |
| `ExpressionEmitter` | 用 `value` 求值、用 `address` 计算地址、用 `condition` 按真假跳转。表达式语句走求值入口，局部变量初始化直接使用返回的值。 |
| `IRGenerateContext` | 各模块共享作用域栈、结构体和函数表、临时名与标签计数器。函数入口的 `alloca` 与函数体指令分开收集，结束函数时一并输出。 |
| `Symbols.java`、`Type.java` | 保存变量的类型与地址、函数签名、数组维度和结构体字段顺序，供名称查找和 LLVM 类型、字段索引计算使用。 |

### 表达式为什么有三个入口

以 `a[i] = b + 1` 为例，`address(a[i])` 根据数组类型和下标生成 `getelementptr`，得到写入位置；`value(b + 1)` 读取变量并生成加法。赋值生成 `store` 后返回刚写入的值，因此外层表达式可以继续使用它。读取 `a[i]` 时则从同一地址生成 `load`。多维数组每次下标访问剥去一层维度，数组形参按地址传递，结构体参数按值传递。

`condition(e, trueLabel, falseLabel)` 负责生成条件跳转。对 `a && b`，只有左侧为真才进入右侧基本块；对 `a || b`，只有左侧为假才进入右侧块。因此 `0 && read()` 会跳过读输入的调用。在 `x = a && b` 这样的值上下文中，`value` 建立真假出口和汇合块，再用 `phi i32` 把两条路径合成整数 `1` 或 `0`。

### 语句控制流的接入位置

当前实现已经生成逻辑表达式内部的分支。`if`、`while` 和显式 `return` 的语句 Visitor 仍待补全：条件语句可复用 `condition`，循环需要从循环体末尾跳回条件块，返回语句需要用 `value` 取得返回值并终结当前块。`IRGenerateContext.emitTerminator` 和 `startBasicBlock` 维护基本块的终结状态；目前函数结束时，尚未终结的块会得到默认零值返回。

## 构建与自测

要求 JDK 17+、ANTLR4 complete JAR、LLVM 19（`opt-19`、`clang-19`）、Python 3.10+ 与 Make。

```bash
make help
make build ANTLR_JAR=/usr/local/share/antlr/antlr.jar
make test ANTLR_JAR=/usr/local/share/antlr/antlr.jar
make test-public ANTLR_JAR=/usr/local/share/antlr/antlr.jar
make check-data
make ir SOURCE=examples/hello.spl
make run SOURCE=examples/hello.spl STDIN=examples/hello.stdin
make handin
make clean
```

`make test` 运行 5 个简单例子及 30 组公开正式测试。行为测试比较程序实际输出，覆盖表达式、声明、函数和语句控制流。

本地调试与正式评测中，生成程序每组输入的执行时限统一为 5 秒。

## 公开测试 `.in/.out` 格式

每个 `.in` 包含一份 SPL 源码和 N 组独立 stdin；第一行 `CASES N` 明确给出输入组数，后续用独占整行的特殊标记分隔：

```text
CASES 2
=== SOURCE ===
int main0() {
    write(read() * 2);
    return 0;
}
=== INPUT 1 ===
10
=== INPUT 2 ===
20
=== END ===
```

对应 `.out` 为直接可读的标准输出：

```text
CASES 2
=== OUTPUT 1 ===
20
=== OUTPUT 2 ===
40
=== END ===
```

格式解析见 `scripts/caseio.py`。不需要统计字节数、进行 Base64 或十六进制编码。`make test` 会自动解析和比较，学生不需要在 `IRGenerator` 中处理测试协议。

## 提交和评分

```bash
make handin
```

生成 `submission.zip`，仅包含 `Splc.g4` 及 `src/main/java/impl/` 下的 Java 文件。**上传该 ZIP，不要上传整个 Starter ZIP。**

正式评分共 10 份 SPL 程序，每份程序 10 组输入，每组 1 分，共 100 分。公开 3 份（30 分），隐藏 7 份（70 分）。同一份 SPL 仅编译一次，然后使用各组 stdin 独立运行。生成或 LLVM 编译失败时，该 SPL 的 10 组均不能得分；其他程序仍独立评测。

Hydro 继续使用已部署的 `cs323project` 自定义语言接口：`submission.zip` → `oj-compile.sh submission.zip /usr/local/share/antlr/antlr.jar` → `project.jar` → `Main`。不要修改公共语言配置。
