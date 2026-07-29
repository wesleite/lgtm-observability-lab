package com.example.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;

import java.util.Map;
import java.util.Random;

@RestController
public class DemoController {

    private static final Logger log = LoggerFactory.getLogger(DemoController.class);
    private static final Random RANDOM = new Random();

    private final RestTemplate restTemplate;

    public DemoController(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    @GetMapping("/api/hello")
    public Map<String, Object> hello() {
        log.info("Recebida requisição em /api/hello");

        String downstream = restTemplate.getForObject("http://localhost:8080/api/downstream", String.class);

        log.info("Resposta do downstream: {}", downstream);
        return Map.of("message", "hello from demo-java-app", "downstream", downstream);
    }

    @GetMapping("/api/downstream")
    public String downstream() throws InterruptedException {
        log.info("Processando chamada downstream");

        Thread.sleep(RANDOM.nextInt(150));

        if (RANDOM.nextInt(10) == 0) {
            log.warn("Latência elevada simulada no downstream");
        }

        return "ok";
    }

    /**
     * Endpoint propositalmente quebrado: sempre lança uma exceção não tratada.
     * Serve para validar que o OTel Java Agent marca o span como erro e
     * correlaciona com o log de ERROR via trace_id/span_id.
     */
    @GetMapping("/api/broken")
    public String broken() {
        log.info("Recebida requisição em /api/broken");

        try {
            int falhaDivisaoPorZero = 1 / (RANDOM.nextInt(1) + 0);
            return "nunca chega aqui: " + falhaDivisaoPorZero;
        } catch (ArithmeticException e) {
            log.error("Falha simulada no endpoint /api/broken", e);
            throw new IllegalStateException("Falha simulada para teste de observabilidade", e);
        }
    }
}
