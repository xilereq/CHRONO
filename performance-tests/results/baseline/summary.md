# Wyniki testów wydajnościowych K6 (`baseline`)

## Podsumowanie scenariuszy K6

| Scenariusz | Żądania | RPS (1/s) | Avg (ms) | Mediana (ms) | p90 (ms) | p95 (ms) | Max (ms) | Błędy (%) |
| :--- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `01-login-burst` | 200 | 61.30 | 2173.45 | 2193.44 | 2365.12 | 2394.02 | 2440.37 | 0.00% |
| `02-employee-day` | 450 | 339.72 | 113.43 | 93.14 | 241.16 | 323.31 | 520.95 | 0.00% |
| `03-applications` | 150 | 298.75 | 107.19 | 82.45 | 213.19 | 227.37 | 260.88 | 0.00% |
| `04-manager-flow` | 80 | 282.64 | 37.88 | 34.20 | 59.51 | 65.56 | 95.30 | 0.00% |
| `05-reports` | 140 | 43.41 | 412.95 | 347.26 | 1392.61 | 1408.20 | 1458.10 | 0.00% |

## Zużycie zasobów Docker (`docker stats`)

| Kontener | Śr. CPU (%) | Max CPU (%) | Szczytowe zużycie RAM | Max RAM (%) |
| :--- | ---: | ---: | ---: | ---: |
| `chrono-backend` | 396.22% | 905.37% | 1.187GiB | 7.69% |
| `chrono-gui` | 0.00% | 0.00% | 16.32MiB | 0.10% |
| `chrono-postgres` | 49.71% | 147.56% | 186.6MiB | 1.18% |

## Wnioski (wąskie gardła)

1. **Logowanie (`01-login-burst`) i koszt CPU (BCrypt):** Przy jednoczesnym uderzeniu 200 użytkowników głównym wąskim gardłem jest weryfikacja hashy BCrypt na CPU w kontenerze `chrono-backend`, co wydłuża p95 czasu odpowiedzi przy braku błędów HTTP.
2. **Generowanie raportów (`05-reports`) i logowanie SQL:** Eksport dokumentów binarnych (`XLSX`, `PDF`) dla zespołów wyraźnie zwiększa alokację pamięci RAM oraz obciążenie CPU, a włączone `spring.jpa.show-sql=true` w konfiguracji Springa generuje dodatkowy narzut I/O przy dużej liczbie zapytań.
