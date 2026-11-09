package fr.mehdi.chessalizer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ChessalizerApplication {

    public static void main(String[] args) {
        SpringApplication.run(ChessalizerApplication.class, args);
    }

}
