package fr.mehdi.chessalizer;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PingController {
    private final GreetingsService greetingsService;

    public PingController(GreetingsService greetingsService) {
        this.greetingsService = greetingsService;
    }

    @GetMapping("/ping")
    public String ping(){
        return greetingsService.hello();
    }
}
