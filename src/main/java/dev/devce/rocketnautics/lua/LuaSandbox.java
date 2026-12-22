package dev.devce.rocketnautics.lua;

import org.luaj.vm2.*;
import org.luaj.vm2.compiler.LuaC;
import org.luaj.vm2.lib.*;
import org.luaj.vm2.lib.jse.JseBaseLib;
import org.luaj.vm2.lib.jse.JseMathLib;

import java.nio.charset.StandardCharsets;

/**
 * Hardened, sandboxed Lua environment.
 * Prevents sandbox escapes, RCE via package.loaded/os/io/luajava/debug,
 * filesystem access via dofile/loadfile, binary bytecode loading via load(),
 * and runaway loops via an internal instruction & deadline budget hook.
 */
public final class LuaSandbox {
    public static final int DEFAULT_MAX_INSTRUCTIONS = 200_000;
    public static final long DEFAULT_MAX_MILLIS = 50L;
    public static final int MAX_SCRIPT_CHARS = 256 * 1024;
    public static final int MAX_STRING_OP_CHARS = 65_536;
    public static final int MAX_CHAR_ARGS = 4096;
    public static final int MAX_PATTERN_CHARS = 1024;

    private LuaSandbox() {}

    public static Globals createSandboxedGlobals() {
        return createSandboxedGlobals(DEFAULT_MAX_INSTRUCTIONS, DEFAULT_MAX_MILLIS);
    }

    public static Globals createSandboxedGlobals(int maxInstructions, long maxMillis) {
        Globals globals = new Globals();

        // 1. Load only safe standard libraries
        globals.load(new JseBaseLib());
        globals.load(new PackageLib());
        globals.load(new Bit32Lib());
        globals.load(new TableLib());
        globals.load(new StringLib());
        globals.load(new CoroutineLib());
        globals.load(new JseMathLib());

        // 2. Install internal execution budget hook (not exposed to Lua scripts)
        BudgetDebugLib budgetLib = new BudgetDebugLib(maxInstructions, maxMillis);
        globals.load(budgetLib);
        globals.debuglib = budgetLib;

        // 3. Install text parser and compiler
        LoadState.install(globals);
        LuaC.install(globals);

        // 4. Wrap load() to strictly allow text chunks only (reject binary Lua bytecode)
        LuaValue rawLoad = globals.get("load");
        if (rawLoad.isfunction()) {
            globals.set("load", new VarArgFunction() {
                @Override
                public Varargs invoke(Varargs args) {
                    LuaValue chunk = args.arg(1);
                    if (chunk.isstring()) {
                        byte[] raw = chunk.checkstring().m_bytes;
                        int off = chunk.checkstring().m_offset;
                        int len = chunk.checkstring().m_length;
                        if (len > MAX_SCRIPT_CHARS) {
                            return varargsOf(NIL, LuaValue.valueOf("script exceeds maximum size"));
                        }
                        if (len > 0 && raw[off] == 0x1B) {
                            return varargsOf(NIL, LuaValue.valueOf("binary Lua chunks are disabled"));
                        }
                        String text = new String(raw, off, len, StandardCharsets.UTF_8);
                        LuaValue name = args.narg() >= 2 ? args.arg(2) : LuaValue.valueOf("load");
                        LuaValue env = args.narg() >= 4 ? args.arg(4) : globals;
                        return rawLoad.invoke(varargsOf(new LuaValue[]{
                                LuaValue.valueOf(text), name, LuaValue.valueOf("t"), env
                        }));
                    }
                    return varargsOf(NIL, LuaValue.valueOf("load only accepts text strings in sandbox"));
                }
            });
        }

        // 5. Remove dangerous I/O, reflection, GC, and debug APIs from global scope
        globals.set("dofile", LuaValue.NIL);
        globals.set("loadfile", LuaValue.NIL);
        globals.set("module", LuaValue.NIL);
        globals.set("require", LuaValue.NIL);
        globals.set("package", LuaValue.NIL);
        globals.set("os", LuaValue.NIL);
        globals.set("io", LuaValue.NIL);
        globals.set("luajava", LuaValue.NIL);
        globals.set("debug", LuaValue.NIL);
        globals.set("collectgarbage", LuaValue.NIL);

        // 6. Harden string library: disable string.dump and bound string.rep / pattern ops against OOM/ReDoS
        LuaValue stringLib = globals.get("string");
        if (stringLib.istable()) {
            stringLib.set("dump", LuaValue.NIL);

            LuaValue rawRep = stringLib.get("rep");
            if (rawRep.isfunction()) {
                stringLib.set("rep", new VarArgFunction() {
                    @Override
                    public Varargs invoke(Varargs args) {
                        LuaString s = args.checkstring(1);
                        int n = args.checkint(2);
                        LuaString sep = args.narg() >= 3 && !args.arg(3).isnil() ? args.checkstring(3) : LuaString.valueOf("");
                        if (n > 0) {
                            long totalLen = (long) s.m_length * n + (long) sep.m_length * Math.max(0, n - 1);
                            if (totalLen > MAX_STRING_OP_CHARS) {
                                throw new LuaError("string.rep output exceeds sandbox limit (" + MAX_STRING_OP_CHARS + " bytes)");
                            }
                        }
                        return rawRep.invoke(args);
                    }
                });
            }

            for (String op : new String[]{"gsub", "find", "match", "gmatch"}) {
                LuaValue rawOp = stringLib.get(op);
                if (rawOp.isfunction()) {
                    stringLib.set(op, new VarArgFunction() {
                        @Override
                        public Varargs invoke(Varargs args) {
                            LuaString s = args.checkstring(1);
                            LuaString pat = args.checkstring(2);
                            if (s.m_length > MAX_STRING_OP_CHARS) {
                                throw new LuaError("string." + op + " input exceeds sandbox limit");
                            }
                            if (pat.m_length > MAX_PATTERN_CHARS) {
                                throw new LuaError("string." + op + " pattern exceeds sandbox limit");
                            }
                            if ("gsub".equals(op)) {
                                LuaValue repl = args.arg(3);
                                int nLimit = args.narg() >= 4 && !args.arg(4).isnil()
                                        ? Math.max(0, args.checkint(4))
                                        : (s.m_length + 1);
                                int maxMatches = Math.min(nLimit, s.m_length + 1);
                                Varargs effectiveArgs = args;
                                if (repl.isstring()) {
                                    int replLen = repl.checkstring().m_length;
                                    if (replLen > MAX_STRING_OP_CHARS || (long) maxMatches * replLen > MAX_STRING_OP_CHARS) {
                                        throw new LuaError("string.gsub output exceeds sandbox limit (" + MAX_STRING_OP_CHARS + " bytes)");
                                    }
                                } else if (repl.isfunction() || repl.istable()) {
                                    final long[] emitted = {0L};
                                    final int[] calls = {0};
                                    final boolean isFunc = repl.isfunction();
                                    LuaValue boundedRepl = new VarArgFunction() {
                                        @Override
                                        public Varargs invoke(Varargs matchArgs) {
                                            if (++calls[0] > MAX_STRING_OP_CHARS) {
                                                throw new LuaError("string.gsub replacement count exceeds sandbox limit");
                                            }
                                            LuaValue out = isFunc
                                                    ? repl.invoke(matchArgs).arg1()
                                                    : repl.get(matchArgs.arg1());
                                            if (out.isstring() || out.isnumber()) {
                                                int pieceLen = out.tojstring().length();
                                                emitted[0] += pieceLen;
                                                if (emitted[0] > MAX_STRING_OP_CHARS) {
                                                    throw new LuaError("string.gsub output exceeds sandbox limit (" + MAX_STRING_OP_CHARS + " bytes)");
                                                }
                                            }
                                            return out;
                                        }
                                    };
                                    effectiveArgs = args.narg() >= 4
                                            ? varargsOf(new LuaValue[]{args.arg(1), args.arg(2), boundedRepl, args.arg(4)})
                                            : varargsOf(new LuaValue[]{args.arg(1), args.arg(2), boundedRepl});
                                }
                                Varargs res = rawOp.invoke(effectiveArgs);
                                if (res.arg1().isstring() && res.arg1().checkstring().m_length > MAX_STRING_OP_CHARS) {
                                    throw new LuaError("string.gsub output exceeds sandbox limit (" + MAX_STRING_OP_CHARS + " bytes)");
                                }
                                return res;
                            }
                            return rawOp.invoke(args);
                        }
                    });
                }
            }

            LuaValue rawFormat = stringLib.get("format");
            if (rawFormat.isfunction()) {
                stringLib.set("format", new VarArgFunction() {
                    @Override
                    public Varargs invoke(Varargs args) {
                        LuaString fmt = args.checkstring(1);
                        if (fmt.m_length > MAX_PATTERN_CHARS) {
                            throw new LuaError("string.format pattern exceeds sandbox limit");
                        }
                        String fmtStr = fmt.tojstring();
                        validateFormatWidths(fmtStr);
                        // Also account for %s / string argument lengths before invoking native format (H-01)
                        long argBytes = fmt.m_length;
                        for (int a = 2; a <= args.narg(); a++) {
                            LuaValue av = args.arg(a);
                            if (av.isstring()) {
                                argBytes += av.checkstring().m_length;
                            }
                            if (argBytes > MAX_STRING_OP_CHARS) {
                                throw new LuaError("string.format arguments exceed sandbox limit (" + MAX_STRING_OP_CHARS + " bytes)");
                            }
                        }
                        Varargs res = rawFormat.invoke(args);
                        if (res.arg1().isstring() && res.arg1().checkstring().m_length > MAX_STRING_OP_CHARS) {
                            throw new LuaError("string.format output exceeds sandbox limit (" + MAX_STRING_OP_CHARS + " bytes)");
                        }
                        return res;
                    }
                });
            }

            LuaValue rawChar = stringLib.get("char");
            if (rawChar.isfunction()) {
                stringLib.set("char", new VarArgFunction() {
                    @Override
                    public Varargs invoke(Varargs args) {
                        if (args.narg() > MAX_CHAR_ARGS) {
                            throw new LuaError("string.char argument count exceeds sandbox limit (" + MAX_CHAR_ARGS + ")");
                        }
                        return rawChar.invoke(args);
                    }
                });
            }
        }

        // 6b. Bound table.concat against OOM expansion
        LuaValue tableLib = globals.get("table");
        if (tableLib.istable()) {
            LuaValue rawConcat = tableLib.get("concat");
            if (rawConcat.isfunction()) {
                tableLib.set("concat", new VarArgFunction() {
                    @Override
                    public Varargs invoke(Varargs args) {
                        LuaTable tbl = args.checktable(1);
                        LuaString sep = args.narg() >= 2 && !args.arg(2).isnil() ? args.checkstring(2) : LuaString.valueOf("");
                        int i = args.narg() >= 3 && !args.arg(3).isnil() ? args.checkint(3) : 1;
                        int j = args.narg() >= 4 && !args.arg(4).isnil() ? args.checkint(4) : tbl.length();
                        if (j >= i) {
                            long count = (long) j - (long) i + 1L;
                            if (count > MAX_STRING_OP_CHARS) {
                                throw new LuaError("table.concat range exceeds sandbox limit");
                            }
                            long totalLen = sep.m_length * Math.max(0L, count - 1L);
                            for (int k = i; k <= j; k++) {
                                LuaValue v = tbl.get(k);
                                if (v.isstring()) {
                                    totalLen += v.checkstring().m_length;
                                } else if (v.isnumber()) {
                                    totalLen += v.tojstring().length();
                                }
                                if (totalLen > MAX_STRING_OP_CHARS) {
                                    throw new LuaError("table.concat output exceeds sandbox limit (" + MAX_STRING_OP_CHARS + " bytes)");
                                }
                            }
                        }
                        return rawConcat.invoke(args);
                    }
                });
            }
        }

        // 7. Reject binary chunk header if passed directly to globals.load
        globals.set("loadstring", globals.get("load"));

        // 8. Wrap pcall/xpcall so caught Lua call-depth errors restore callDepth cleanly (H-01)
        for (String callName : new String[]{"pcall", "xpcall"}) {
            LuaValue rawCall = globals.get(callName);
            if (rawCall.isfunction()) {
                globals.set(callName, new VarArgFunction() {
                    @Override
                    public Varargs invoke(Varargs args) {
                        int savedDepth = budgetLib.callDepth;
                        try {
                            return rawCall.invoke(args);
                        } finally {
                            budgetLib.callDepth = savedDepth;
                        }
                    }
                });
            }
        }

        return globals;
    }

    /**
     * Resets the instruction and wall-clock execution budget before running a frame/call.
     */
    public static void resetBudget(Globals globals) {
        if (globals != null && globals.debuglib instanceof BudgetDebugLib budgetLib) {
            budgetLib.reset();
        }
    }

    /**
     * Loads a text Lua script safely, rejecting binary chunks and oversized inputs.
     */
    public static LuaValue loadTextScript(Globals globals, String script, String chunkName) {
        if (script == null) {
            throw new LuaError("script is null");
        }
        if (script.length() > MAX_SCRIPT_CHARS) {
            throw new LuaError("script exceeds maximum allowed size");
        }
        if (!script.isEmpty() && script.charAt(0) == '\u001b') {
            throw new LuaError("binary Lua chunks are disabled");
        }
        resetBudget(globals);
        return globals.load(new java.io.ByteArrayInputStream(script.getBytes(java.nio.charset.StandardCharsets.UTF_8)), chunkName, "t", globals);
    }

    private static final int MAX_CALL_DEPTH = 128;

    private static final class BudgetDebugLib extends DebugLib {
        private final int maxInstructions;
        private final long maxNanos;
        private int instructions;
        private int callDepth;
        private long deadlineNanos;

        private BudgetDebugLib(int maxInstructions, long maxMillis) {
            this.maxInstructions = Math.max(1_000, maxInstructions);
            this.maxNanos = Math.max(1L, maxMillis) * 1_000_000L;
            reset();
        }

        private void reset() {
            this.instructions = 0;
            this.callDepth = 0;
            this.deadlineNanos = System.nanoTime() + this.maxNanos;
        }

        @Override
        public void onCall(org.luaj.vm2.LuaClosure c, Varargs varargs, LuaValue[] stack) {
            // Check limit BEFORE incrementing so pcall-caught overflows never leak callDepth (H-01)
            if (this.callDepth >= MAX_CALL_DEPTH) {
                throw new LuaError("Lua call stack depth limit exceeded (" + MAX_CALL_DEPTH + ")");
            }
            this.callDepth++;
            super.onCall(c, varargs, stack);
        }

        @Override
        public void onReturn() {
            if (this.callDepth > 0) {
                this.callDepth--;
            }
            super.onReturn();
        }

        @Override
        public void onInstruction(int pc, Varargs v, int top) {
            int count = ++this.instructions;
            if (count > this.maxInstructions) {
                throw new LuaError("Lua instruction limit exceeded");
            }
            if ((count & 0x3F) == 0 && System.nanoTime() > this.deadlineNanos) {
                throw new LuaError("Lua execution time limit exceeded");
            }
            super.onInstruction(pc, v, top);
        }
    }

    private static void validateFormatWidths(String fmt) {
        int len = fmt.length();
        long estimated = len;
        for (int i = 0; i < len; i++) {
            if (fmt.charAt(i) != '%') continue;
            if (i + 1 < len && fmt.charAt(i + 1) == '%') {
                i++;
                continue;
            }
            int j = i + 1;
            while (j < len && "-+ #0".indexOf(fmt.charAt(j)) >= 0) j++;
            long width = 0;
            while (j < len && Character.isDigit(fmt.charAt(j))) {
                width = Math.min(MAX_STRING_OP_CHARS + 1L, width * 10L + (fmt.charAt(j) - '0'));
                j++;
            }
            long prec = 0;
            if (j < len && fmt.charAt(j) == '.') {
                j++;
                while (j < len && Character.isDigit(fmt.charAt(j))) {
                    prec = Math.min(MAX_STRING_OP_CHARS + 1L, prec * 10L + (fmt.charAt(j) - '0'));
                    j++;
                }
            }
            if (width > MAX_STRING_OP_CHARS || prec > MAX_STRING_OP_CHARS) {
                throw new LuaError("string.format width/precision exceeds sandbox limit");
            }
            estimated += Math.max(width, prec);
            if (estimated > MAX_STRING_OP_CHARS) {
                throw new LuaError("string.format estimated output exceeds sandbox limit");
            }
            i = j;
        }
    }
}
