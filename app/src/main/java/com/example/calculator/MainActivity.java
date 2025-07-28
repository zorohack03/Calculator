package com.example.calculator;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;



public class MainActivity extends AppCompatActivity {

    EditText input;
    StringBuilder expression = new StringBuilder();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        input = findViewById(R.id.i);

        int[] numberIds = {
                R.id.b0, R.id.b1, R.id.b2, R.id.b3, R.id.b4,
                R.id.b5, R.id.b6, R.id.b7, R.id.b8, R.id.b9
        };

        int[] operatorIds = {
                R.id.bt, R.id.bx, R.id.bs, R.id.by
        };

        String[] operatorSymbols = { "+", "*", "-", "/" };

        for (int id : numberIds) {
            Button btn = findViewById(id);
            btn.setOnClickListener(view -> {
                expression.append(btn.getText().toString());
                input.setText(expression.toString());
            });
        }

        for (int i = 0; i < operatorIds.length; i++) {
            Button btn = findViewById(operatorIds[i]);
            String op = operatorSymbols[i];
            btn.setOnClickListener(view -> {
                expression.append(op);
                input.setText(expression.toString());
            });
        }

        Button clear = findViewById(R.id.bc);
        clear.setOnClickListener(view -> {
            expression.setLength(0);
            input.setText("");
        });

        Button equals = findViewById(R.id.bz);
        equals.setOnClickListener(view -> {
            String expr = expression.toString();

            // 🚀 Check for a special expression
            if (expr.equals("1234+0")) {
                // Launch another activity
                Intent intent = new Intent(MainActivity.this, Secure_chat.class);
                startActivity(intent);
                expression.setLength(0);
                input.setText("");
                return;
            }

            // ✅ Normal evaluation
            try {
                double result = evaluate(expr);
                input.setText(String.valueOf(result));
                expression.setLength(0);
            } catch (Exception e) {
                input.setText("Error");
                expression.setLength(0);
            }
        });
    }

    // VERY BASIC expression evaluator (no parentheses, no priority)
    private double evaluate(String expr) {
        // Replace X with *
        expr = expr.replace("X", "*");

        // Split and compute (no operator precedence here)
        double result = 0;
        char operator = '+';
        String number = "";

        for (int i = 0; i < expr.length(); i++) {
            char ch = expr.charAt(i);

            if (Character.isDigit(ch) || ch == '.') {
                number += ch;
            }

            if (!Character.isDigit(ch) || i == expr.length() - 1) {
                if (number.isEmpty()) continue;

                double num = Double.parseDouble(number);
                switch (operator) {
                    case '+': result += num; break;
                    case '-': result -= num; break;
                    case '*': result *= num; break;
                    case '/': result /= num; break;
                }
                operator = ch;
                number = "";
            }
        }

        return result;
    }
}