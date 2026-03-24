import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.TimeUnit;

public class Main {
  private static String originalSttyConfig = null;
  private static class PathMatch {
    String text;
    boolean isDirectory;

    PathMatch(String text, boolean isDirectory) {
      this.text = text;
      this.isDirectory = isDirectory;
    }
  }

  private static String runShellCommand(String command) throws IOException, InterruptedException {
    Process p = new ProcessBuilder("sh", "-c", command).start();
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    InputStream is = p.getInputStream();
    int b;
    while ((b = is.read()) != -1) {
      out.write(b);
    }
    p.waitFor();
    return out.toString().trim();
  }

  private static void enableRawMode() {
    try {
      originalSttyConfig = runShellCommand("stty -g </dev/tty");
      runShellCommand("stty -icanon -echo min 1 time 0 </dev/tty");
      Runtime.getRuntime().addShutdownHook(new Thread(() -> {
        try {
          if (originalSttyConfig != null && !originalSttyConfig.isEmpty()) {
            new ProcessBuilder("sh", "-c", "stty " + originalSttyConfig + " </dev/tty").start().waitFor();
          }
        } catch (Exception ignored) {
        }
      }));
    } catch (Exception ignored) {
    }
  }

  private static List<String> getCommandMatches(String buffer, Map<String, String> commands) {
    List<String> matches = new ArrayList<>();

    if (buffer.indexOf(' ') != -1)
      return matches;

    if ("echo".startsWith(buffer))
      matches.add("echo");
    if ("exit".startsWith(buffer))
      matches.add("exit");

    for (String name : commands.keySet()) {
      if (name.startsWith(buffer))
        matches.add(name);
    }

    Collections.sort(matches);
    List<String> unique = new ArrayList<>();
    String prev = null;
    for (String m : matches) {
      if (!m.equals(prev))
        unique.add(m);
      prev = m;
    }
    return unique;
  }

  private static String longestCommonPrefix(List<String> values) {
    if (values.isEmpty())
      return "";

    String prefix = values.get(0);
    for (int i = 1; i < values.size(); i++) {
      String s = values.get(i);
      int j = 0;
      int limit = Math.min(prefix.length(), s.length());
      while (j < limit && prefix.charAt(j) == s.charAt(j))
        j++;
      prefix = prefix.substring(0, j);
      if (prefix.isEmpty())
        break;
    }
    return prefix;
  }

  private static List<PathMatch> getFilenameMatches(String currentBuffer, String cwd) {
    List<PathMatch> matches = new ArrayList<>();
    int lastSpace = currentBuffer.lastIndexOf(' ');
    if (lastSpace == -1)
      return matches;

    String token = currentBuffer.substring(lastSpace + 1);
    String dirPart = "";
    String prefix = token;
    int lastSlash = token.lastIndexOf('/');
    if (lastSlash != -1) {
      dirPart = token.substring(0, lastSlash + 1);
      prefix = token.substring(lastSlash + 1);
    }

    File dir;
    if (dirPart.isEmpty()) {
      dir = new File(cwd);
    } else {
      File rawDir = new File(dirPart);
      dir = rawDir.isAbsolute() ? rawDir : new File(cwd, dirPart);
    }
    File[] files = dir.listFiles();
    if (files == null)
      return matches;

    for (File f : files) {
      String name = f.getName();
      if (name.startsWith(prefix))
        matches.add(new PathMatch(dirPart + name, f.isDirectory()));
    }
    matches.sort(Comparator.comparing(m -> m.text));
    return matches;
  }

  private static void redrawPromptLine(String currentText, String previousText) {
    System.out.print("\r$ " + currentText);
    int extra = previousText.length() - currentText.length();
    for (int i = 0; i < extra; i++)
      System.out.print(" ");
    for (int i = 0; i < extra; i++)
      System.out.print("\b");
    System.out.flush();
  }

  private static String readCommandLine(Map<String, String> commands, List<String> historyEntries, String cwd)
      throws IOException {
    StringBuilder buffer = new StringBuilder();
    boolean sawTabOnCurrentBuffer = false;
    String tabBufferSnapshot = "";
    int historyCursor = historyEntries.size();

    while (true) {
      int b = System.in.read();
      if (b == -1)
        return null;

      char c = (char) b;

      if (c == '\n') {
        System.out.print("\n");
        System.out.flush();
        return buffer.toString();
      }

      if (c == '\r')
        continue;

      if (c == 27) { // ESC
        int b2 = System.in.read();
        int b3 = System.in.read();
        if (b2 == '[' && b3 == 'A') { // Up arrow
          if (!historyEntries.isEmpty() && historyCursor > 0) {
            String old = buffer.toString();
            historyCursor--;
            String recalled = historyEntries.get(historyCursor);
            buffer.setLength(0);
            buffer.append(recalled);
            redrawPromptLine(buffer.toString(), old);
          }
          sawTabOnCurrentBuffer = false;
          tabBufferSnapshot = "";
          continue;
        }
        if (b2 == '[' && b3 == 'B') { // Down arrow
          String old = buffer.toString();
          if (historyCursor < historyEntries.size()) {
            historyCursor++;
            if (historyCursor == historyEntries.size()) {
              buffer.setLength(0);
            } else {
              String recalled = historyEntries.get(historyCursor);
              buffer.setLength(0);
              buffer.append(recalled);
            }
            redrawPromptLine(buffer.toString(), old);
          }
          sawTabOnCurrentBuffer = false;
          tabBufferSnapshot = "";
          continue;
        }
        continue;
      }

      if (c == '\t') {
        String current = buffer.toString();
        if (current.indexOf(' ') == -1) {
          List<String> matches = getCommandMatches(current, commands);
          if (matches.size() == 1) {
            String completion = matches.get(0) + " ";
            String suffix = completion.substring(buffer.length());
            buffer.append(suffix);
            System.out.print(suffix);
            System.out.flush();
            sawTabOnCurrentBuffer = false;
            tabBufferSnapshot = "";
          } else {
            if (matches.size() > 1) {
              String lcp = longestCommonPrefix(matches);
              if (lcp.length() > current.length()) {
                String suffix = lcp.substring(current.length());
                buffer.append(suffix);
                System.out.print(suffix);
                System.out.flush();
                sawTabOnCurrentBuffer = false;
                tabBufferSnapshot = "";
              } else {
                if (sawTabOnCurrentBuffer && tabBufferSnapshot.equals(current)) {
                  String listing = String.join("  ", matches);
                  System.out.print("\n" + listing + "\n$ " + current);
                  System.out.flush();
                  sawTabOnCurrentBuffer = false;
                  tabBufferSnapshot = "";
                } else {
                  System.out.print('\u0007');
                  System.out.flush();
                  sawTabOnCurrentBuffer = true;
                  tabBufferSnapshot = current;
                }
              }
            } else {
              System.out.print('\u0007');
              System.out.flush();
              sawTabOnCurrentBuffer = false;
              tabBufferSnapshot = "";
            }
          }
        } else {
          List<PathMatch> fileMatches = getFilenameMatches(current, cwd);
          if (fileMatches.size() == 1) {
            int lastSpace = current.lastIndexOf(' ');
            String token = current.substring(lastSpace + 1);
            PathMatch match = fileMatches.get(0);
            String completion = match.text + (match.isDirectory ? "/" : " ");
            String suffix = completion.substring(token.length());
            buffer.append(suffix);
            System.out.print(suffix);
            System.out.flush();
            sawTabOnCurrentBuffer = false;
            tabBufferSnapshot = "";
          } else if (fileMatches.size() > 1) {
            int lastSpace = current.lastIndexOf(' ');
            String token = current.substring(lastSpace + 1);
            List<String> matchTexts = new ArrayList<>();
            for (PathMatch match : fileMatches)
              matchTexts.add(match.text);

            String lcp = longestCommonPrefix(matchTexts);
            if (lcp.length() > token.length()) {
              String suffix = lcp.substring(token.length());
              buffer.append(suffix);
              System.out.print(suffix);
              System.out.flush();
              sawTabOnCurrentBuffer = false;
              tabBufferSnapshot = "";
            } else {
              if (sawTabOnCurrentBuffer && tabBufferSnapshot.equals(current)) {
                List<String> displayMatches = new ArrayList<>();
                for (PathMatch match : fileMatches)
                  displayMatches.add(match.text + (match.isDirectory ? "/" : ""));
                String listing = String.join("  ", displayMatches);
                System.out.print("\n" + listing + "\n$ " + current);
                System.out.flush();
                sawTabOnCurrentBuffer = false;
                tabBufferSnapshot = "";
              } else {
                System.out.print('\u0007');
                System.out.flush();
                sawTabOnCurrentBuffer = true;
                tabBufferSnapshot = current;
              }
            }
          } else {
            System.out.print('\u0007');
            System.out.flush();
            sawTabOnCurrentBuffer = false;
            tabBufferSnapshot = "";
          }
        }
        continue;
      }

      sawTabOnCurrentBuffer = false;
      tabBufferSnapshot = "";

      if (c == 127 || c == '\b') {
        if (buffer.length() > 0) {
          buffer.setLength(buffer.length() - 1);
          System.out.print("\b \b");
          System.out.flush();
        }
        continue;
      }

      buffer.append(c);
      System.out.print(c);
      System.out.flush();
    }
  }

  private static String[] tokenize(String input) {
    List<String> tokens = new ArrayList<>();
    StringBuilder current = new StringBuilder();

    boolean inSingle = false;
    boolean inDouble = false;
    boolean escaping = false;

    for (int i = 0; i < input.length(); i++) {
      char c = input.charAt(i);

      if (escaping) {
        if (inSingle) {
          current.append(c);
        } else if (inDouble) {
          if (c == '"' || c == '\\' || c == '$')
            current.append(c);
          else
            current.append('\\').append(c);
        } else {
          current.append(c);
        }
        escaping = false;
        continue;
      }

      if (c == '\\' && !inSingle) {
        escaping = true;
        continue;
      }

      if (!inSingle && !inDouble) {

        if (c == '2' && i + 2 < input.length() && input.charAt(i + 1) == '>' && input.charAt(i + 2) == '>') {
          if (current.length() > 0) {
            tokens.add(current.toString());
            current.setLength(0);
          }
          tokens.add("2>>");
          i += 2;
          continue;
        }

        if (c == '2' && i + 1 < input.length() && input.charAt(i + 1) == '>') {
          if (current.length() > 0) {
            tokens.add(current.toString());
            current.setLength(0);
          }
          tokens.add("2>");
          i++;
          continue;
        }

        if (c == '1' && i + 2 < input.length() && input.charAt(i + 1) == '>' && input.charAt(i + 2) == '>') {
          if (current.length() > 0) {
            tokens.add(current.toString());
            current.setLength(0);
          }
          tokens.add("1>>");
          i += 2;
          continue;
        }

        if (c == '1' && i + 1 < input.length() && input.charAt(i + 1) == '>') {
          if (current.length() > 0) {
            tokens.add(current.toString());
            current.setLength(0);
          }
          tokens.add("1>");
          i++;
          continue;
        }

        if (c == '>' && i + 1 < input.length() && input.charAt(i + 1) == '>') {
          if (current.length() > 0) {
            tokens.add(current.toString());
            current.setLength(0);
          }
          tokens.add(">>");
          i++;
          continue;
        }

        if (c == '>') {
          if (current.length() > 0) {
            tokens.add(current.toString());
            current.setLength(0);
          }
          tokens.add(">");
          continue;
        }

        if (c == '|') {
          if (current.length() > 0) {
            tokens.add(current.toString());
            current.setLength(0);
          }
          tokens.add("|");
          continue;
        }
      }

      if (c == '\'' && !inDouble) {
        inSingle = !inSingle;
        continue;
      }
      if (c == '"' && !inSingle) {
        inDouble = !inDouble;
        continue;
      }

      if (Character.isWhitespace(c) && !inSingle && !inDouble) {
        if (current.length() > 0) {
          tokens.add(current.toString());
          current.setLength(0);
        }
      } else {
        current.append(c);
      }
    }

    if (escaping)
      current.append('\\');
    if (current.length() > 0)
      tokens.add(current.toString());

    return tokens.toArray(new String[0]);
  }

  private static void writeOutputToFile(String path, String text, boolean append) throws IOException {
    FileWriter fw = new FileWriter(path, append);
    fw.write(text);
    fw.close();
  }

  private static void prepareRedirectFile(String path, boolean append) throws IOException {
    if (path == null)
      return;
    FileWriter fw = new FileWriter(path, append);
    fw.close();
  }

  private static void writeStdout(String text, String stdoutFile, boolean appendStdout) throws IOException {
    if (stdoutFile == null)
      System.out.print(text);
    else
      writeOutputToFile(stdoutFile, text, appendStdout);
  }

  private static void writeStderr(String text, String stderrFile, boolean appendStderr) throws IOException {
    if (stderrFile == null)
      System.err.print(text);
    else
      writeOutputToFile(stderrFile, text, appendStderr);
  }

  private static String runBuiltinAndCapture(String[] tokens, Set<String> builtins, Map<String, String> commands, String cwd)
      throws IOException {
    String cmd = tokens[0];

    if (cmd.equals("echo")) {
      StringBuilder out = new StringBuilder();
      for (int i = 1; i < tokens.length; i++) {
        out.append(tokens[i]);
        if (i < tokens.length - 1)
          out.append(" ");
      }
      out.append("\n");
      return out.toString();
    }

    if (cmd.equals("pwd"))
      return cwd + "\n";

    if (cmd.equals("type")) {
      if (tokens.length < 2)
        return "";
      String name = tokens[1];
      if (builtins.contains(name))
        return name + " is a shell builtin\n";
      if (commands.containsKey(name))
        return name + " is " + commands.get(name) + "\n";
      return name + ": not found\n";
    }

    return "";
  }

  private static byte[] runExternalAndCapture(String[] tokens, String cwd) throws Exception {
    ProcessBuilder pb = new ProcessBuilder(tokens);
    pb.directory(new File(cwd));
    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
    Process p = pb.start();

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (InputStream is = p.getInputStream()) {
      byte[] buf = new byte[8192];
      int n;
      while ((n = is.read(buf)) != -1)
        out.write(buf, 0, n);
    }
    p.waitFor();
    return out.toByteArray();
  }

  private static void runExternalWithInput(String[] tokens, String cwd, byte[] input) throws Exception {
    ProcessBuilder pb = new ProcessBuilder(tokens);
    pb.directory(new File(cwd));
    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
    Process p = pb.start();

    try (OutputStream os = p.getOutputStream()) {
      os.write(input);
      os.flush();
    } catch (IOException ignored) {
    }

    try (InputStream is = p.getInputStream()) {
      byte[] buf = new byte[8192];
      int n;
      while ((n = is.read(buf)) != -1) {
        System.out.write(buf, 0, n);
        System.out.flush();
      }
    }
    p.waitFor();
  }

  private static void executeExternalPipeline(List<String[]> stages, String cwd) throws Exception {
    List<Process> processes = new ArrayList<>();
    for (String[] stage : stages) {
      ProcessBuilder pb = new ProcessBuilder(stage);
      pb.directory(new File(cwd));
      pb.redirectError(ProcessBuilder.Redirect.INHERIT);
      processes.add(pb.start());
    }

    List<Thread> pipeThreads = new ArrayList<>();
    for (int i = 0; i < processes.size() - 1; i++) {
      Process from = processes.get(i);
      Process to = processes.get(i + 1);
      Thread t = new Thread(() -> {
        try (InputStream leftOut = from.getInputStream();
            OutputStream rightIn = to.getOutputStream()) {
          byte[] buf = new byte[8192];
          int n;
          while ((n = leftOut.read(buf)) != -1) {
            rightIn.write(buf, 0, n);
            rightIn.flush();
          }
        } catch (IOException ignored) {
        }
      });
      t.start();
      pipeThreads.add(t);
    }

    Process last = processes.get(processes.size() - 1);
    Thread outputThread = new Thread(() -> {
      try (InputStream rightOut = last.getInputStream()) {
        byte[] buf = new byte[8192];
        int n;
        while ((n = rightOut.read(buf)) != -1) {
          System.out.write(buf, 0, n);
          System.out.flush();
        }
      } catch (IOException ignored) {
      }
    });
    outputThread.start();

    last.waitFor();
    for (int i = 0; i < processes.size() - 1; i++) {
      Process p = processes.get(i);
      if (p.isAlive()) {
        p.destroy();
        p.waitFor(1, TimeUnit.SECONDS);
        if (p.isAlive())
          p.destroyForcibly();
      }
    }
    for (Process p : processes) {
      if (p != last)
        p.waitFor();
    }

    for (Thread t : pipeThreads)
      t.join();
    outputThread.join();
  }

  public static void main(String[] args) throws Exception {
    enableRawMode();

    String cwd = System.getProperty("user.dir");

    Set<String> builtins = new HashSet<>(Arrays.asList("exit", "echo", "pwd", "cd", "type", "history"));
    List<String> historyEntries = new ArrayList<>();
    int[] historyAppendCursor = new int[] { 0 };
    String histFile = System.getenv("HISTFILE");

    if (histFile != null && !histFile.isEmpty()) {
      try (BufferedReader reader = new BufferedReader(new FileReader(histFile))) {
        String line;
        while ((line = reader.readLine()) != null) {
          if (!line.isEmpty())
            historyEntries.add(line);
        }
      } catch (IOException ignored) {
      }
      historyAppendCursor[0] = historyEntries.size();
    }

    Map<String, String> commands = new HashMap<>();
    String PATH = System.getenv("PATH");
    for (String d : PATH.split(":")) {
      File dir = new File(d);
      File[] files = dir.listFiles();
      if (files == null)
        continue;

      for (File f : files) {
        if (Files.isExecutable(f.toPath())) {
          commands.put(f.getName(), f.getAbsolutePath());
        }
      }
    }

    while (true) {

      System.out.print("$ ");
      System.out.flush();
      String input = readCommandLine(commands, historyEntries, cwd);
      if (input == null)
        break;

      if (input.trim().isEmpty())
        continue;
      historyEntries.add(input);

      String[] tokens = tokenize(input);
      if (tokens.length == 0)
        continue;

      int pipeCount = 0;
      for (String t : tokens) {
        if (t.equals("|"))
          pipeCount++;
      }

      if (pipeCount > 0) {
        List<String[]> stages = new ArrayList<>();
        List<String> currentStage = new ArrayList<>();
        boolean invalidPipeline = false;

        for (String t : tokens) {
          if (t.equals("|")) {
            if (currentStage.isEmpty()) {
              invalidPipeline = true;
              break;
            }
            stages.add(currentStage.toArray(new String[0]));
            currentStage.clear();
          } else {
            currentStage.add(t);
          }
        }

        if (currentStage.isEmpty())
          invalidPipeline = true;
        else
          stages.add(currentStage.toArray(new String[0]));

        if (invalidPipeline) {
          writeStderr("invalid pipeline\n", null, false);
          continue;
        }

        boolean allExternal = true;
        for (String[] stage : stages) {
          if (builtins.contains(stage[0])) {
            allExternal = false;
          } else if (!commands.containsKey(stage[0])) {
            writeStderr(stage[0] + ": command not found\n", null, false);
            invalidPipeline = true;
            break;
          }
        }
        if (invalidPipeline)
          continue;

        if (allExternal) {
          executeExternalPipeline(stages, cwd);
          continue;
        }

        byte[] pipedBytes = new byte[0];
        for (int i = 0; i < stages.size(); i++) {
          String[] stage = stages.get(i);
          boolean isLast = i == stages.size() - 1;
          boolean isBuiltin = builtins.contains(stage[0]);

          if (isLast) {
            if (isBuiltin) {
              String out = runBuiltinAndCapture(stage, builtins, commands, cwd);
              if (!out.isEmpty())
                System.out.print(out);
            } else {
              runExternalWithInput(stage, cwd, pipedBytes);
            }
            break;
          }

          if (isBuiltin)
            pipedBytes = runBuiltinAndCapture(stage, builtins, commands, cwd).getBytes();
          else
            pipedBytes = runExternalAndCapture(stage, cwd);
        }
        continue;
      }

      String stdoutFile = null;
      String stderrFile = null;
      boolean appendStdout = false;
      boolean appendStderr = false;
      List<String> cmdWords = new ArrayList<>();

      for (int i = 0; i < tokens.length; i++) {
        String t = tokens[i];

        if (t.equals(">") || t.equals("1>")) {
          stdoutFile = tokens[i + 1];
          appendStdout = false;
          i++;
        } else if (t.equals(">>") || t.equals("1>>")) {
          stdoutFile = tokens[i + 1];
          appendStdout = true;
          i++;
        } else if (t.equals("2>")) {
          stderrFile = tokens[i + 1];
          appendStderr = false;
          i++;
        } else if (t.equals("2>>")) {
          stderrFile = tokens[i + 1];
          appendStderr = true;
          i++;
        } else {
          cmdWords.add(t);
        }
      }

      tokens = cmdWords.toArray(new String[0]);
      if (tokens.length == 0)
        continue;

      prepareRedirectFile(stdoutFile, appendStdout);
      prepareRedirectFile(stderrFile, appendStderr);

      String cmd = tokens[0];

      if (cmd.equals("exit")) {
        if (histFile != null && !histFile.isEmpty()) {
          try (BufferedWriter writer = new BufferedWriter(new FileWriter(histFile, true))) {
            for (int i = historyAppendCursor[0]; i < historyEntries.size(); i++) {
              writer.write(historyEntries.get(i));
              writer.newLine();
            }
            historyAppendCursor[0] = historyEntries.size();
          } catch (IOException ignored) {
          }
        }
        System.exit(0);
      }

      else if (cmd.equals("echo")) {
        StringBuilder out = new StringBuilder();
        for (int i = 1; i < tokens.length; i++) {
          out.append(tokens[i]);
          if (i < tokens.length - 1)
            out.append(" ");
        }
        out.append("\n");

        writeStdout(out.toString(), stdoutFile, appendStdout);
      }

      else if (cmd.equals("pwd")) {
        String out = cwd + "\n";

        writeStdout(out, stdoutFile, appendStdout);
      }

      else if (cmd.equals("cd")) {
        String target = tokens.length < 2 ? "~" : tokens[1];
        String home = System.getenv("HOME");
        File dir;

        if (target.equals("~"))
          dir = new File(home);
        else if (target.startsWith("~/"))
          dir = new File(home, target.substring(2));
        else {
          File raw = new File(target);
          dir = raw.isAbsolute() ? raw : new File(cwd, target);
        }

        File canon = dir.getCanonicalFile();
        if (canon.exists() && canon.isDirectory())
          cwd = canon.getAbsolutePath();
        else
          writeStderr("cd: " + target + ": No such file or directory\n", stderrFile, appendStderr);
      }

      else if (cmd.equals("type")) {
        String name = tokens[1];
        String out;

        if (builtins.contains(name))
          out = name + " is a shell builtin\n";
        else if (commands.containsKey(name))
          out = name + " is " + commands.get(name) + "\n";
        else
          out = name + ": not found\n";

        writeStdout(out, stdoutFile, appendStdout);
      }

      else if (cmd.equals("history")) {
        if (tokens.length >= 3 && tokens[1].equals("-r")) {
          try (BufferedReader reader = new BufferedReader(new FileReader(tokens[2]))) {
            String line;
            while ((line = reader.readLine()) != null) {
              if (!line.isEmpty())
                historyEntries.add(line);
            }
            historyAppendCursor[0] = historyEntries.size();
          } catch (IOException ignored) {
          }
          continue;
        }
        if (tokens.length >= 3 && tokens[1].equals("-w")) {
          try (BufferedWriter writer = new BufferedWriter(new FileWriter(tokens[2], false))) {
            for (String entry : historyEntries) {
              writer.write(entry);
              writer.newLine();
            }
            historyAppendCursor[0] = historyEntries.size();
          } catch (IOException ignored) {
          }
          continue;
        }
        if (tokens.length >= 3 && tokens[1].equals("-a")) {
          try (BufferedWriter writer = new BufferedWriter(new FileWriter(tokens[2], true))) {
            for (int i = historyAppendCursor[0]; i < historyEntries.size(); i++) {
              writer.write(historyEntries.get(i));
              writer.newLine();
            }
            historyAppendCursor[0] = historyEntries.size();
          } catch (IOException ignored) {
          }
          continue;
        }

        StringBuilder out = new StringBuilder();
        int start = 0;
        if (tokens.length >= 2) {
          try {
            int n = Integer.parseInt(tokens[1]);
            if (n < historyEntries.size())
              start = historyEntries.size() - n;
          } catch (NumberFormatException ignored) {
            start = 0;
          }
        }
        for (int i = start; i < historyEntries.size(); i++) {
          out.append(String.format("%5d  %s%n", i + 1, historyEntries.get(i)));
        }
        writeStdout(out.toString(), stdoutFile, appendStdout);
      }

      else if (commands.containsKey(cmd)) {

        ProcessBuilder pb = new ProcessBuilder(tokens);
        pb.directory(new File(cwd));

        if (stdoutFile != null) {
          if (appendStdout)
            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(stdoutFile)));
          else
            pb.redirectOutput(new File(stdoutFile));
        }


        if (stderrFile != null) {
          if (appendStderr)
            pb.redirectError(ProcessBuilder.Redirect.appendTo(new File(stderrFile)));
          else
            pb.redirectError(new File(stderrFile));
        } else {
          pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        Process p = pb.start();

        if (stdoutFile == null) {
          InputStream is = p.getInputStream();
          int b;
          while ((b = is.read()) != -1) {
            System.out.write(b);
          }
        }

        p.waitFor();
      }

      else {
        writeStderr(cmd + ": command not found\n", stderrFile, appendStderr);
      }
    }
  }
}
