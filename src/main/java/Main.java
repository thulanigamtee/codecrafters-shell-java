import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {

        String[] builtInCommands = {"exit", "echo", "type"};

        Scanner scanner = new Scanner(System.in);
    

        while(true) {
          System.out.print("$ ");

          String input = scanner.nextLine();

          // splits input into 2 parts using space
          String[] parts = input.split(" ", 2);
          String command = parts[0];
          String argument = "";

          if(parts.length > 1) argument = parts[1];

          if(command.equals("exit")) break;

          if(command.equals("echo")) {
            System.out.println(argument);

          } else if(command.equals("type")) {

            boolean found = false;

            for(String builtIn: builtInCommands) {
              if(argument.equals(builtIn)) {
                System.out.println(argument + " is a shell builtin");
                found = true;
                break;
              }
            }

            if(!found) System.out.println("invalid_mango_command: not found");

          } else System.out.println(command + ": command not found");

           
        }

        scanner.close();
    }
}
