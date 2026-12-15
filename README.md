# Subway NoCoin Bot v2.1

Bot de Accessibility Service para Subway Surfers, desafio **No-Coin**, agora com visão de tela.

## O que mudou na v2.1

- Janelas de leitura realinhadas com as 3 pistas (calibradas a partir de um print real do jogo)
- O bot agora aprende a "paleta do chão" (madeira, trilhos etc.) nos primeiros ~2 segundos da corrida e marca como obstáculo o que não combina com ela. Isso corrige o excesso de falsos obstáculos
- Se a cena mudar (menu para corrida, túnel), ele recalibra sozinho e não faz gestos enquanto calibra

## O que mudou na v2

- Tira screenshot da tela (~3 por segundo, só em memória, nada vai pra galeria)
- Analisa 3 pistas em 6 faixas de profundidade e detecta obstáculos (cor diferente do chão) e moedas (amarelo)
- Decide sozinho: sai da pista com obstáculo, evita moedas, pula quando todas as pistas estão bloqueadas
- Só age dentro do Subway Surfers (sem ghost tap) e espera o jogo abrir sozinho, sem se desligar
- Detecta menu/game over (tela parada) e pausa os gestos
- Botão **Teste de visão** que mostra o que o bot está enxergando

## Modos

- **Seguro**: moeda pesa pouco, prioriza sobreviver
- **Agressivo**: moeda pesa muito, desvia mais cedo (foco no No-Coin)

## Instalar

1. Desinstale a versão antiga do bot (cada build do GitHub tem assinatura diferente)
2. Instale o `app-debug.apk` novo
3. Abra o app, toque em **Abrir Configurações de Acessibilidade** e ative o serviço
4. Escolha o modo e toque em **INICIAR BOT**
5. Abra o Subway Surfers e comece a corrida

## Teste de visão (calibração)

1. No app, toque em **Teste de visão**
2. Em até 6 segundos, abra o Subway Surfers e deixe numa corrida
3. Volte pro app: aparece a imagem com os quadrados verdes (livre), vermelhos (obstáculo) e amarelos (moeda)
4. Se os quadrados não estiverem em cima das 3 pistas, ajuste `centerX`, `horizonY`, `refY` e `refSpacing` em `Vision.kt` (objeto `Geo`)
5. No teste, o bot calibra o chão com o próprio frame, então o ideal é tirar o print no começo da corrida

## Limites conhecidos

- O Android só permite ~3 screenshots por segundo pelo Accessibility Service, então o bot reage mais devagar que um humano
- A detecção é por cor, sem IA: fases com chão muito colorido podem gerar erros
- Não é perfeito, mas já enxerga o jogo

## Gerar o APK (GitHub Actions)

Envie a pasta pro GitHub. Na aba **Actions**, o **Build APK** gera o artefato **SubwayNoCoinBot-apk**.

---
Feito por Breadcrumb
