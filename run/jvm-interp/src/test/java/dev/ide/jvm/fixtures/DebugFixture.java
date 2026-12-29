package dev.ide.jvm.fixtures;

/** Fixture for the VM debugger tests: line numbers matter, see DebuggerTest. */
public class DebugFixture {
    public static class Box {
        public int value;
        public Box(int value) {
            this.value = value;
        }
    }

    public static int add(int x, int y) {
        int total = x + y;
        return total;
    }

    public static int compute(int n) {
        Box box = new Box(n);
        int doubled = add(box.value, box.value);
        int result = doubled + 1;
        return result;
    }
}
