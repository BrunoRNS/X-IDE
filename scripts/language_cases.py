#!/usr/bin/env python3
"""Language samples shared by the worker verification scripts.

Every sample programs the same contract: read two integers and print their sum,
or read ``n`` and print a checksum computed with a linear/quadratic loop. The
samples are used by the end-to-end role checks and by the worker self-test, so a
new supported language only needs one entry here.

Author: BrunoRNS
"""

from __future__ import annotations

# Per-language source, file name, memory floor and loop sizes. The quadratic
# size is tuned so the run is clearly CPU-bound but still finishes well inside
# the default timeout on the reference machine.
LANGUAGES: dict[str, dict] = {
    "c": {
        "file": "main.c",
        "memory": 512,
        "sum": (
            "#include <stdio.h>\n"
            "int main(void){long long a,b;if(scanf(\"%lld %lld\",&a,&b)!=2)return 1;"
            "printf(\"%lld\\n\",a+b);return 0;}\n"
        ),
        "linear": (
            "#include <stdio.h>\n"
            "int main(void){long long n;if(scanf(\"%lld\",&n)!=1)return 1;long long s=0;"
            "for(long long i=1;i<=n;i++)s=(s+i)%1000000007;"
            "printf(\"%lld\\n\",s);return 0;}\n"
        ),
        "quadratic": (
            "#include <stdio.h>\n"
            "int main(void){long long n;if(scanf(\"%lld\",&n)!=1)return 1;long long c=0;"
            "for(long long i=0;i<n;i++)for(long long j=0;j<n;j++)"
            "if(((i*31+j*17)&1)==0)c++;printf(\"%lld\\n\",c);return 0;}\n"
        ),
        "n_linear": 5_000_000,
        "n_quadratic": 50_000,
    },
    "cpp": {
        "file": "main.cpp",
        "memory": 512,
        "sum": (
            "#include <cstdio>\n"
            "int main(){long long a,b;std::scanf(\"%lld %lld\",&a,&b);"
            "std::printf(\"%lld\\n\",a+b);}\n"
        ),
        "linear": (
            "#include <cstdio>\n"
            "int main(){long long n;std::scanf(\"%lld\",&n);long long s=0;"
            "for(long long i=1;i<=n;i++)s=(s+i)%1000000007;"
            "std::printf(\"%lld\\n\",s);}\n"
        ),
        "quadratic": (
            "#include <cstdio>\n"
            "int main(){long long n;std::scanf(\"%lld\",&n);long long c=0;"
            "for(long long i=0;i<n;i++)for(long long j=0;j<n;j++)"
            "if(((i*31+j*17)&1)==0)c++;std::printf(\"%lld\\n\",c);}\n"
        ),
        "n_linear": 5_000_000,
        "n_quadratic": 15_000,
    },
    "rust": {
        "file": "main.rs",
        "memory": 512,
        "sum": (
            "use std::io::{self, Read};\n"
            "fn main(){let mut s=String::new();io::stdin().read_to_string(&mut s).unwrap();"
            "let v:Vec<i64>=s.split_whitespace().map(|x|x.parse().unwrap()).collect();"
            "println!(\"{}\",v[0]+v[1]);}\n"
        ),
        "linear": (
            "use std::io::{self, Read};\n"
            "fn main(){let mut s=String::new();io::stdin().read_to_string(&mut s).unwrap();"
            "let n:i64=s.trim().parse().unwrap();let mut t:i64=0;"
            "for i in 1..=n{t=(t+i)%1000000007;}println!(\"{}\",t);}\n"
        ),
        "quadratic": (
            "use std::io::{self, Read};\n"
            "fn main(){let mut s=String::new();io::stdin().read_to_string(&mut s).unwrap();"
            "let n:i64=s.trim().parse().unwrap();let mut c:i64=0;"
            "for i in 0..n{for j in 0..n{if (i*31+j*17)%2==0{c+=1;}}}println!(\"{}\",c);}\n"
        ),
        "n_linear": 5_000_000,
        "n_quadratic": 12_000,
    },
    "go": {
        "file": "main.go",
        "memory": 512,
        "sum": (
            "package main\n"
            "import \"fmt\"\n"
            "func main(){var a,b int64;fmt.Scan(&a,&b);fmt.Println(a+b)}\n"
        ),
        "linear": (
            "package main\n"
            "import \"fmt\"\n"
            "func main(){var n int64;fmt.Scan(&n);var s int64;"
            "for i:=int64(1);i<=n;i++{s=(s+i)%1000000007};fmt.Println(s)}\n"
        ),
        "quadratic": (
            "package main\n"
            "import \"fmt\"\n"
            "func main(){var n int64;fmt.Scan(&n);var c int64;"
            "for i:=int64(0);i<n;i++{for j:=int64(0);j<n;j++{"
            "if (i*31+j*17)%2==0{c++}}};fmt.Println(c)}\n"
        ),
        "n_linear": 5_000_000,
        "n_quadratic": 12_000,
    },
    "java": {
        "file": "Main.java",
        "memory": 1024,
        "sum": (
            "import java.util.*;\n"
            "public class Main{public static void main(String[] x){Scanner s=new Scanner(System.in);"
            "System.out.println(s.nextLong()+s.nextLong());}}\n"
        ),
        "linear": (
            "import java.util.*;\n"
            "public class Main{public static void main(String[] x){Scanner s=new Scanner(System.in);"
            "long n=s.nextLong(),t=0;for(long i=1;i<=n;i++)t=(t+i)%1000000007;"
            "System.out.println(t);}}\n"
        ),
        "quadratic": (
            "import java.util.*;\n"
            "public class Main{public static void main(String[] x){Scanner s=new Scanner(System.in);"
            "long n=s.nextLong(),c=0;for(long i=0;i<n;i++)for(long j=0;j<n;j++)"
            "if(((i*31+j*17)&1)==0)c++;System.out.println(c);}}\n"
        ),
        "n_linear": 5_000_000,
        "n_quadratic": 50_000,
    },
    "kotlin": {
        "file": "main.kt",
        "memory": 1024,
        "sum": (
            "val v = readLine()!!.trim().split(Regex(\"\\\\s+\"))\n"
            "println(v[0].toLong() + v[1].toLong())\n"
        ),
        "linear": (
            "val n = readLine()!!.trim().toLong()\n"
            "var t = 0L\n"
            "for (i in 1L..n) t = (t + i) % 1000000007\n"
            "println(t)\n"
        ),
        "quadratic": (
            "val n = readLine()!!.trim().toLong()\n"
            "var c = 0L\n"
            "for (i in 0L until n) for (j in 0L until n)\n"
            "    if ((i * 31 + j * 17) % 2 == 0L) c++\n"
            "println(c)\n"
        ),
        "n_linear": 2_000_000,
        "n_quadratic": 60_000,
    },
    "groovy": {
        "file": "main.groovy",
        "memory": 1024,
        "sum": (
            "def v = System.in.text.trim().split(/\\s+/)\n"
            "println v[0].toLong() + v[1].toLong()\n"
        ),
        "linear": (
            "def n = System.in.text.trim().toLong()\n"
            "long t = 0\n"
            "for (long i = 1; i <= n; i++) t = (t + i) % 1000000007L\n"
            "println t\n"
        ),
        "quadratic": (
            "def n = System.in.text.trim().toLong()\n"
            "long c = 0\n"
            "for (long i = 0; i < n; i++) for (long j = 0; j < n; j++)\n"
            "    if ((((i * 31) + (j * 17)) & 1L) == 0L) c++\n"
            "println c\n"
        ),
        "n_linear": 500_000,
        "n_quadratic": 6_000,
    },
    "csharp": {
        "file": "main.cs",
        "memory": 512,
        "sum": (
            "using System;\n"
            "class Program{static void Main(){var v=Console.ReadLine().Split();"
            "Console.WriteLine(long.Parse(v[0])+long.Parse(v[1]));}}\n"
        ),
        "linear": (
            "using System;\n"
            "class Program{static void Main(){long n=long.Parse(Console.ReadLine());long t=0;"
            "for(long i=1;i<=n;i++)t=(t+i)%1000000007;Console.WriteLine(t);}}\n"
        ),
        "quadratic": (
            "using System;\n"
            "class Program{static void Main(){long n=long.Parse(Console.ReadLine());long c=0;"
            "for(long i=0;i<n;i++)for(long j=0;j<n;j++)"
            "if(((i*31+j*17)&1)==0)c++;Console.WriteLine(c);}}\n"
        ),
        "n_linear": 2_000_000,
        "n_quadratic": 12_000,
    },
    "javascript": {
        "file": "main.js",
        "memory": 256,
        "sum": (
            "const v=require('fs').readFileSync(0,'utf8').trim().split(/\\s+/).map(Number);"
            "console.log(v[0]+v[1]);\n"
        ),
        "linear": (
            "const n=Number(require('fs').readFileSync(0,'utf8').trim());"
            "let t=0;for(let i=1;i<=n;i++)t=(t+i)%1000000007;console.log(t);\n"
        ),
        "quadratic": (
            "const n=Number(require('fs').readFileSync(0,'utf8').trim());"
            "let c=0;for(let i=0;i<n;i++)for(let j=0;j<n;j++)"
            "if(((i*31+j*17)&1)===0)c++;console.log(c);\n"
        ),
        "n_linear": 1_000_000,
        "n_quadratic": 25_000,
    },
    "python3": {
        "file": "main.py",
        "memory": 256,
        "sum": "a, b = map(int, input().split())\nprint(a + b)\n",
        "linear": (
            "n = int(input())\n"
            "t = 0\n"
            "for i in range(1, n + 1):\n"
            "    t = (t + i) % 1000000007\n"
            "print(t)\n"
        ),
        "quadratic": (
            "n = int(input())\n"
            "c = 0\n"
            "for i in range(n):\n"
            "    for j in range(n):\n"
            "        if ((i * 31 + j * 17) & 1) == 0:\n"
            "            c += 1\n"
            "print(c)\n"
        ),
        "n_linear": 500_000,
        "n_quadratic": 2_500,
    },
}

IO_SAMPLES: dict[str, dict] = {
    "c": {
        "code": (
            "#include <stdio.h>\n"
            "int main(void) { int value; if (scanf(\"%d\", &value) != 1) return 1;"
            "printf(\"%d\\n\", value); return 0; }\n"
        ),
        "input": "42\n",
        "output": "42\n",
    },
    "cpp": {
        "code": (
            "#include <bits/stdc++.h>\n"
            "using namespace std;\n"
            "int main() { string line; if (!getline(cin, line)) return 1;"
            "cout << line << '\\n'; return 0; }\n"
        ),
        "input": "io-check-42\n",
        "output": "io-check-42\n",
    },
    "java": {
        "code": (
            "import java.util.Scanner;\n"
            "public class Main {\n"
            "    private static final Scanner SCANNER = new Scanner(System.in);\n"
            "    public static void main(String[] args) {\n"
            "        String value = SCANNER.nextLine();\n"
            "        System.out.println(value);\n"
            "    }\n"
            "}\n"
        ),
        "input": "io-check-42\n",
        "output": "io-check-42\n",
        "breakpoint": 6,
    },
    "kotlin": {
        "code": "val value = readLine()!!\nprintln(value)\n",
        "input": "io-check-42\n",
        "output": "io-check-42\n",
    },
    "python3": {
        "code": "value = input()\nprint(value)\n",
        "input": "io-check-42\n",
        "output": "io-check-42\n",
        "breakpoint": 2,
    },
    "javascript": {
        "code": (
            "const fs = require('fs');\n"
            "const input = fs.readFileSync(0, 'utf8').trimEnd();\n"
            "console.log(input);\n"
        ),
        "input": "io-check-42\n",
        "output": "io-check-42\n",
        "breakpoint": 3,
    },
    "go": {
        "code": (
            "package main\n"
            "import \"fmt\"\n"
            "func main() {\n"
            "    var line string\n"
            "    fmt.Scanln(&line)\n"
            "    fmt.Println(line)\n"
            "}\n"
        ),
        "input": "io-check-42\n",
        "output": "io-check-42\n",
        "breakpoint": 6,
    },
    "rust": {
        "code": (
            "use std::io;\n"
            "fn main() {\n"
            "    let mut line = String::new();\n"
            "    io::stdin().read_line(&mut line).unwrap();\n"
            "    println!(\"{}\", line.trim_end());\n"
            "}\n"
        ),
        "input": "io-check-42\n",
        "output": "io-check-42\n",
    },
    "groovy": {
        "code": (
            "def line = System.in.newReader().readLine()\n"
            "println line\n"
        ),
        "input": "io-check-42\n",
        "output": "io-check-42\n",
    },
    "csharp": {
        "code": (
            "using System;\n"
            "public class Program {\n"
            "    public static void Main(string[] args) {\n"
            "        string line = Console.ReadLine();\n"
            "        Console.WriteLine(line);\n"
            "    }\n"
            "}\n"
        ),
        "input": "io-check-42\n",
        "output": "io-check-42\n",
    },
}

# Source that must be rejected by the compiler of each compiled language.
COMPILE_ERRORS = {
    "c": "#include <stdio.h>\nint main( { return 0; }\n",
    "cpp": "int main( { return 0; }\n",
    "rust": "fn main( { }\n",
    "go": "package main\nfunc main( {\n",
    "java": "public class Main { int x = ; }\n",
    "kotlin": "val value: Int = \"not an int\"\nprintln(value)\n",
    "groovy": "def x = \n",
    "csharp": "class Program { static void Main( { } }\n",
}

# Debug samples. Only these four languages are debuggable by SIMPLE-IDE 1.1.0.
DEBUG_SAMPLES = {
    "python3": {
        "file": "main.py",
        "code": "value = 40 + 2\nprint(\"debug-ok\", value)\n",
        "breakpoint": 2,
        "expected": "debug-ok 42",
    },
    "javascript": {
        "file": "main.js",
        "code": "const value = 40 + 2;\nconsole.log('debug-ok', value);\n",
        "breakpoint": 2,
        "expected": "debug-ok 42",
    },
    "go": {
        "file": "main.go",
        "code": (
            "package main\n"
            "import \"fmt\"\n"
            "func main() {\n"
            "    value := 40 + 2\n"
            "    fmt.Println(\"debug-ok\", value)\n"
            "}\n"
        ),
        "breakpoint": 5,
        "expected": "debug-ok 42",
    },
    "java": {
        "file": "Main.java",
        "code": (
            "public class Main {\n"
            "    public static void main(String[] args) {\n"
            "        int value = 40 + 2;\n"
            "        System.out.println(\"debug-ok \" + value);\n"
            "    }\n"
            "}\n"
        ),
        "breakpoint": 4,
        "expected": "debug-ok 42",
    },
}

DEBUGGABLE = tuple(DEBUG_SAMPLES)
NOT_DEBUGGABLE = "cpp"


def test_payload(language: str, code: str, input_text: str = "", timeout_ms: int | None = None) -> dict:
    """Builds a ``/test`` payload for one language."""

    spec = LANGUAGES[language]
    payload = {
        "language": language,
        "fileName": spec["file"],
        "code": code,
        "input": input_text,
        "memoryMb": spec["memory"],
    }
    if timeout_ms is not None:
        payload["timeoutMs"] = timeout_ms
    return payload


def submit_payload(language: str, subtasks: list[dict], timeout_ms: int | None = None) -> dict:
    """Builds a ``/submit`` payload for one language."""

    spec = LANGUAGES[language]
    payload = {
        "language": language,
        "fileName": spec["file"],
        "code": spec["sum"],
        "memoryMb": spec["memory"],
        "subtasks": subtasks,
    }
    if timeout_ms is not None:
        payload["timeoutMs"] = timeout_ms
    return payload


def sum_case(language: str, a: int, b: int) -> tuple[dict, str]:
    """Returns the two-integer sample payload and its expected output."""

    return test_payload(language, LANGUAGES[language]["sum"], f"{a} {b}\n"), f"{a + b}\n"


def io_case(language: str) -> tuple[dict, str]:
    """Returns an input/print sample matching the client code examples."""

    sample = IO_SAMPLES[language]
    return test_payload(language, sample["code"], sample["input"]), sample["output"]


def timing_case(language: str, quadratic: bool) -> tuple[dict, str, int]:
    """Returns a linear or quadratic timing payload, expected output and size."""

    spec = LANGUAGES[language]
    size = spec["n_quadratic"] if quadratic else spec["n_linear"]
    code = spec["quadratic"] if quadratic else spec["linear"]
    expected = size * size // 2 if quadratic else size * (size + 1) // 2 % 1_000_000_007
    return test_payload(language, code, f"{size}\n", 60_000), f"{expected}\n", size
