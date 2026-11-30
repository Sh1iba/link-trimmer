package io.github.sh1iba.linktrimmer;

import io.github.sh1iba.linktrimmer.cli.ConsoleApp;
import io.github.sh1iba.linktrimmer.core.LinkShortener;

import java.nio.charset.StandardCharsets;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        var charset = System.console() == null ? StandardCharsets.UTF_8 : System.console().charset();
        try (var input = new Scanner(System.in, charset)) {
            new ConsoleApp(new LinkShortener()).run(input, System.out);
        }
    }
}
