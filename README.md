# SB Chaves (app de chaves do SoundBeat)

App Android para o dono do SoundBeat criar **chaves de uso** com prazo e cuidar das contas.
Usa o mesmo Firebase do SoundBeat (repositório [TV-online](https://github.com/XProzzinho/TV-online)).

**Baixar:** https://github.com/XProzzinho/SoundBeat-uso/releases/latest/download/SoundBeatChaves.apk

## O que ele faz

- **Gerar:** escolhe o prazo (30 dias, 90 dias, 1 ano ou vitalício), quantas chaves (1 a 50) e uma anotação
  (ex.: "para o João"). Depois é só tocar em **Copiar** ou **Mandar** (WhatsApp etc.).
- **Chaves:** todas as chaves, livres e usadas, quem usou, quando e quando o acesso vence. Toque numa chave para
  copiar, mandar ou apagar (só as livres).
- **Contas:** quem usa o SoundBeat, se está ativa, vencida ou desativada. Toque numa conta para
  **renovar** (mais 30 dias, 90 dias, 1 ano, ou deixar vitalício) ou **desativar/reativar**.

O prazo da chave começa a contar **no dia em que a pessoa usa a chave**, não no dia em que você gera.
Quando o acesso vence, o SoundBeat mostra "Seu acesso venceu" e a pessoa pode colocar uma chave nova.

## Configurar (uma vez)

1. **Secrets deste repositório** (Settings > Secrets and variables > Actions > New repository secret),
   com os mesmos valores do repositório TV-online:
   - `FIREBASE_API_KEY` = a Chave de API da Web do Firebase (começa com `AIza`)
   - `FIREBASE_PROJECT_ID` = o ID do projeto
2. Gerar o app: Actions > Gerar APK > Run workflow. O APK sai na página de releases (link acima).
3. **Virar administrador:** no Firebase, Firestore, coleção `admins`, documento com o **ID igual ao UID** da sua conta
   (o UID está em Authentication > Usuários).
4. **Regras do banco:** cole o arquivo `firebase/firestore.rules` do TV-online em Firestore > Regras > Publicar.

## Onde as coisas ficam no banco

- `chaves/{CHAVE}`: `usada`, `dias` (0 = vitalícia), `nota`, `criadaEm`; quando usada: `uid`, `email`, `usadaEm`.
- `contas/{uid}`: `email`, `chave`, `ativa`, `dias`, `inicio`, `criadaEm`, e `venceEm` quando você renova pelo app.
- Chaves e contas antigas, sem `dias`, valem como **vitalícias**.
