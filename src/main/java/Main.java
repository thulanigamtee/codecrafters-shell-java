import java.io.BufferedReader;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.util.*;

public class Main {

  private static String[] tokenize(String input) {

    List<String> tokens = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    boolean inSingleQuote = false;
    boolean inDoubleQuote = false;
    boolean escaping = false;

    for (int i = 0; i < input.length(); i++) {
      char c = input.charAt(i);

      if (escaping) {
        if (inSingleQuote) {
          current.append(c);
        } else if (inDoubleQuote) {
          if (c == '"' || c == '\\' || c == '$') {
            current.append(c);
          } else {
            current.append('\\').append(c);
          }
        } else {
          current.append(c);
        }
        escaping = false;
        continue;
      }

      if (c == '\\' && !inSingleQuote) {
        escaping = true;
        continue;
      }

      if (c == '\'' && !inDoubleQuote) {
        inSingleQuote = !inSingleQuote;
        continue;
      }

      if (c == '"' && !inSingleQuote) {
        inDoubleQuote = !inDoubleQuote;
        continue;
      }

      if (!inSingleQuote && !inDoubleQuote) {

        if (c == '>') {
          if (i + 1 < input.length() && input.charAt(i + 1) == '>') {
            if (current.length() > 0) {
              tokens.add(current.toString());
              current.setLength(0);
            }
            tokens.add(">>");
          } else {
            if (current.length() > 0) {
              tokens.add(current.toString());
              current.setLength(0);
            }
            tokens.add(">");
          }
          continue;
        }

        if (c == '<') {
          if (current.length() > 0) {
            tokens.add(current.toString());
            current.setLength(0);
          }
          tokens.add("<");
          continue;
        }

      }

      if (Character.isWhitespace(c) && !inSingleQuote && !inDoubleQuote) {
        if (current.length() > 0) {
          tokens.add(current.toString());
          current.setLength(0);
        }
      } else {
        current.append(c);
      }
    }

    if (escaping) {
      current.append('\\');
    }

    if (current.length() > 0) {
      tokens.add(current.toString());
    }

    return tokens.toArray(new String[0]);

  }

  private static void writeToFile(String file, String text, boolean append) throws IOException {
    FileWriter fw = new FileWriter(file, append);
    fw.write(text);
    fw.close();
  }

  public static void main(String[] args) throws Exception {

    Scanner scanner = new Scanner(System.in);
    String cwd = System.getProperty("user.dir");
    Set<String> builtins = new HashSet<>(Arrays.asList(new String[] { "exit", "echo", "type", "pwd", "cd" }));

    String PATH = System.getenv("PATH");
    Map<String, String> commands = new HashMap<String, String>();

    for (String dir : PATH.split(":")) {

      File dirFile = new File(dir);
      File[] children = dirFile.listFiles();

      if (children == null) {
        continue;
      }

      for (File file : dirFile.listFiles()) {
        if (Files.isExecutable(file.toPath())) {
          commands.put(file.getName(), file.getAbsolutePath());
        }
      }
    }

    while (true) {

      System.out.print("$ ");

      String input = scanner.nextLine();
      if (input.isEmpty()) {
        continue;
      }
      String[] words = tokenize(input);
      String cmd = words[0];

      String stdoutFile = null;
      String stdinFile = null;
      boolean append = false;
      List<String> cmdWords = new ArrayList<>();

      for (int i = 0; i < words.length; i++) {
        switch (words[i]) {
          case ">":
            stdoutFile = words[++i];
            append = false;
            break;

          case ">>":
            stdoutFile = words[++i];
            append = true;
            break;

          case "<":
            stdinFile = words[++i];
            break;

          default:
            cmdWords.add(words[i]);
        }
      }

      words = cmdWords.toArray(new String[0]);
      if (words.length == 0) {
        continue;
      }

      if (cmd.equals("exit")) {
        System.exit(0);
      } else if (cmd.equals("echo")) {
        for (int i = 1; i < words.length; i++) {
          System.out.print(words[i]);
          if (i < words.length - 1)
            System.out.print(" ");
        }
        System.out.println();
      } else if (cmd.equals("pwd")) {
        System.out.println(cwd);
      } else if (cmd.equals("cd")) {
        String target;

        if (words.length < 2) {
          target = "~";
        } else {
          target = words[1];
        }

        String home = System.getenv("HOME");

        File dir;

        if (target.equals("~")) {
          dir = new File(home);
        } else if (target.startsWith("~/")) {
          dir = new File(home, target.substring(2));
        } else {
          File raw = new File(target);

          if (raw.isAbsolute()) {
            dir = raw;
          } else {
            dir = new File(cwd, target);
          }
        }

        File canonicalDir = dir.getCanonicalFile();

        if (canonicalDir.exists() && canonicalDir.isDirectory()) {
          cwd = canonicalDir.getAbsolutePath();
        } else {
          System.out.println("cd: " + target + ": No such file or directory");
        }

      } else if (cmd.equals("type")) {

        String subcmd = words[1];

        if (builtins.contains(subcmd)) {
          System.out.println(subcmd + " is a shell builtin");
        } else if (commands.containsKey(subcmd)) {
          System.out.println(subcmd + " is " + commands.get(subcmd));
        } else {
          System.out.println(subcmd + ": not found");
        }
      } else if (commands.containsKey(cmd)) {
        ProcessBuilder processBuilder = new ProcessBuilder(words);
        Process process = processBuilder.start();
        BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
        String line;
        while ((line = reader.readLine()) != null) {
          System.out.println(line);
        }
      } else {
        System.out.println(input + ": command not found");
      }
    }
  }
}
