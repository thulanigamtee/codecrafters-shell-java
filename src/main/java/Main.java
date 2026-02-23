import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        // System.out.print("$ ");
        Scanner scanner = new Scanner(System.in);
        // String input = scanner.nextLine();
        // scanner.close();
        // System.out.println(input + ": command not found");

        while(true) {
          System.out.print("$ ");

          String input = scanner.nextLine();
          if(input.equals("exit")) break;
          if(input.startsWith("echo")) {
            if(input.length() > 5) {
            System.out.println(input.substring(5, input.length()));
            }
          } else {
            System.out.println(input + ": command not found");
          }
        }
    }
}
