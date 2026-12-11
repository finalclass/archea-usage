# Niewydane

- Pomiar Antigravity używa polecenia `agy usage --json` zamiast trybu promptu `agy -p /usage`, więc zapytanie o limit nigdy nie trafi do modelu.
- Brak programu `agy` jest zgłaszany jako niedostępny dostawca, a nie brak klucza.
- Instalatory na ROG-u zapisują w jednostkach systemd ścieżkę Deno niezależną od wersji (link `latest` z mise), a kolektor Antigravity dostaje stały `PATH`. Aktualizacja Deno albo Antigravity CLI nie zatrzymuje już pomiarów.

# 1.4.1

- Antigravity pokazuje zużycie limitu Gemini, tak samo jak Claude, Codex i Grok. Nieruszona pula to 0%, wyczerpana to 100%.
- Wyświetlana liczba zgadza się teraz z kolorem ostrzeżenia, paskiem i „Najwyższym zużyciem”, które już wcześniej liczyły zużycie. Wcześniej nieruszona pula pokazywała 100% przy zwykłym kolorze i pustym pasku.
- Zniknął podpis „Pozostały limit”. Terminy odnowienia zostają bez zmian.

# 1.4.0

- Antigravity pokazuje pozostałe limity Gemini: tygodniowy, pięciogodzinny oraz osobną pulę Gemini 4 Argon, z terminami odnowienia.
- Nowa karta działa w panelu komputera i widżecie Androida. Zachowuje ostatni pomiar przy awarii i ostrzega o nieaktualnych danych.
- Pomiar korzysta z zalogowanego Antigravity CLI, bez zużywania tokenów modelu i bez przenoszenia danych logowania Google.
