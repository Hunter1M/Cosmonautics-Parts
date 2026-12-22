package dev.devce.rocketnautics.lua;

import org.junit.jupiter.api.Test;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaValue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LuaSandboxTest {
    @Test
    void initializesBit32WithoutExposingPackageApis() {
        Globals globals = LuaSandbox.createSandboxedGlobals();

        assertEquals(1, globals.get("bit32").get("band").call(LuaValue.valueOf(3), LuaValue.valueOf(1)).checkint());
        assertTrue(globals.get("package").isnil());
        assertTrue(globals.get("require").isnil());
        assertTrue(globals.get("os").isnil());
        assertTrue(globals.get("io").isnil());
        assertTrue(globals.get("luajava").isnil());
        assertTrue(globals.get("debug").isnil());
        assertTrue(globals.get("collectgarbage").isnil());
        assertTrue(globals.get("string").get("dump").isnil());
    }

    @Test
    void rejectsBinaryChunksAndBinaryMode() {
        Globals globals = LuaSandbox.createSandboxedGlobals();

        assertThrows(LuaError.class, () -> LuaSandbox.loadTextScript(globals, "\u001bLuaQ", "bad.lua"));
        LuaValue loadRes = globals.get("load").call(LuaValue.valueOf("\u001bLuaQ"), LuaValue.valueOf("x"), LuaValue.valueOf("b"));
        assertTrue(loadRes.isnil());
    }

    @Test
    void enforcesInstructionBudgetOnInfiniteLoops() {
        Globals globals = LuaSandbox.createSandboxedGlobals(5_000, 1_000L);
        LuaValue chunk = LuaSandbox.loadTextScript(globals, "while true do end", "loop.lua");
        assertThrows(LuaError.class, chunk::call);
    }

    @Test
    void rejectsOversizedScripts() {
        Globals globals = LuaSandbox.createSandboxedGlobals();
        String huge = " ".repeat(LuaSandbox.MAX_SCRIPT_CHARS + 1);
        assertThrows(LuaError.class, () -> LuaSandbox.loadTextScript(globals, huge, "huge.lua"));
    }

    @Test
    void boundsStringRepAndPatternOperationsAgainstMemoryDos() {
        Globals globals = LuaSandbox.createSandboxedGlobals();

        LuaValue ok = LuaSandbox.loadTextScript(globals, "return string.rep('ab', 5)", "rep_ok.lua").call();
        assertEquals("ababababab", ok.checkjstring());

        LuaValue repBomb = LuaSandbox.loadTextScript(globals, "return string.rep('a', 100000)", "rep_bomb.lua");
        assertThrows(LuaError.class, repBomb::call);

        LuaValue patBomb = LuaSandbox.loadTextScript(
                globals,
                "local p = string.rep('a', 1500); return string.find('abc', p)",
                "pat_bomb.lua");
        assertThrows(LuaError.class, patBomb::call);

        LuaValue gsubBomb = LuaSandbox.loadTextScript(
                globals,
                "local s = string.rep('a', 1000); local r = string.rep('b', 100); return string.gsub(s, 'a', r)",
                "gsub_bomb.lua");
        assertThrows(LuaError.class, gsubBomb::call);
    }

    @Test
    void boundsGsubCallbacksTablesFormatConcatAndCharAgainstMemoryDos() {
        Globals globals = LuaSandbox.createSandboxedGlobals();

        // Function callback gsub bomb (H-01)
        LuaValue fnGsubBomb = LuaSandbox.loadTextScript(
                globals,
                "local s = string.rep('a', 200); local big = string.rep('x', 500); return string.gsub(s, 'a', function() return big end)",
                "fn_gsub_bomb.lua");
        assertThrows(LuaError.class, fnGsubBomb::call);

        // Table replacement gsub bomb (H-01)
        LuaValue tblGsubBomb = LuaSandbox.loadTextScript(
                globals,
                "local s = string.rep('a', 200); local t = { a = string.rep('x', 500) }; return string.gsub(s, 'a', t)",
                "tbl_gsub_bomb.lua");
        assertThrows(LuaError.class, tblGsubBomb::call);

        // string.format huge width/precision bomb (H-01)
        LuaValue fmtBomb = LuaSandbox.loadTextScript(
                globals,
                "return string.format('%999999s', 'x')",
                "fmt_bomb.lua");
        assertThrows(LuaError.class, fmtBomb::call);

        // Valid string.format still works
        LuaValue fmtOk = LuaSandbox.loadTextScript(
                globals,
                "return string.format('alt=%04d%%', 42)",
                "fmt_ok.lua").call();
        assertEquals("alt=0042%", fmtOk.checkjstring());

        // table.concat output cap (H-01)
        LuaValue concatBomb = LuaSandbox.loadTextScript(
                globals,
                "local t = {}; local big = string.rep('z', 2000); for i = 1, 50 do t[i] = big end; return table.concat(t)",
                "concat_bomb.lua");
        assertThrows(LuaError.class, concatBomb::call);

        // string.char excessive arg count cap (H-01)
        LuaValue charBomb = LuaSandbox.loadTextScript(
                globals,
                "local t = {}; for i = 1, 5000 do t[i] = 65 end; return string.char(table.unpack(t))",
                "char_bomb.lua");
        assertThrows(LuaError.class, charBomb::call);

        // string.format %s argument byte-sum cap (H-01)
        LuaValue fmtArgsBomb = LuaSandbox.loadTextScript(
                globals,
                "local big = string.rep('x', 20000); return string.format('%s%s%s%s', big, big, big, big)",
                "fmt_args_bomb.lua");
        assertThrows(LuaError.class, fmtArgsBomb::call);

        // Deep recursion call-depth guard throws LuaError, not StackOverflowError (H-01)
        LuaValue recurseBomb = LuaSandbox.loadTextScript(
                globals,
                "local function f(n) return f(n + 1) + 1 end; return f(0)",
                "recurse_bomb.lua");
        assertThrows(LuaError.class, recurseBomb::call);

        // pcall-caught non-tail recursion must not leak callDepth and break subsequent calls in the same frame (H-01)
        LuaValue pcallRecurse = LuaSandbox.loadTextScript(
                globals,
                "local function f(n) return f(n + 1) + 1 end; for i = 1, 5 do pcall(f, 0) end; local function ok() return 7 end; return ok()",
                "pcall_recurse.lua").call();
        assertEquals(7, pcallRecurse.checkint());
    }
}
