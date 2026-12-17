# SB Painel (painel do dono do SoundBeat)

App Android para o dono do SoundBeat acompanhar quem usa o app. Não tem mais chave de uso:
qualquer pessoa cria a conta no SoundBeat e entra direto. Aqui você vê:

- o **e-mail** de cada conta;
- quem está **online agora** (bolinha verde; o SoundBeat avisa a cada 1 minuto enquanto está aberto ou tocando);
- **quanto tempo** cada pessoa já usou o app no total, e desde quando tem conta;
- se a pessoa é **ativa** (usou nos últimos 7 dias), **pouco ativa** (nos últimos 30) ou **parada**;
- o aparelho e a versão do app.

- **Resumo:** contas no total, online agora, quem usou hoje, contas novas (hoje e na semana), tempo de uso de todos,
  média por pessoa, quem mais usa, contas novas, quem está online e as versões do app em uso.
- **Festa:** escolhe o estilo da tela de festa na TV, pelo BeatPlay instalado neste mesmo celular.
- **Anúncios:** imagens que cobrem a TV por uns 10 segundos entre as músicas, em todos os BeatPlay instalados (**para todos**)
  ou só num cliente. Cada BeatPlay aparece sozinho na lista, com o código que está nas Configurações dele.
- **Aviso de conta nova:** notificação no celular quando alguém cria conta (confere a cada 15 minutos; dá pra desligar no Resumo).
- **Ordem da lista:** online primeiro, mais tempo de uso ou mais novas.

Toque numa conta para ver tudo dela (tempo total, média por dia, quando criou, última vez online, aparelho, versão) e:
escrever uma **anotação** que só você vê (ex.: "meu primo"), **pôr prazo** (30 dias, 90 dias, 1 ano, ou vitalício),
**copiar** ou **mandar e-mail**, e **desativar/reativar**.
A lista se atualiza sozinha a cada 30 segundos enquanto o painel está aberto.

**Baixar:** https://github.com/XProzzinho/SoundBeat-uso/releases/latest/download/SoundBeatChaves.apk

## Configurar (uma vez)

1. **Secrets deste repositório** (Settings > Secrets and variables > Actions > New repository secret),
   com os mesmos valores do repositório SoundBeat:
   - `FIREBASE_API_KEY` = a Chave de API da Web do Firebase (começa com `AIza`)
   - `FIREBASE_PROJECT_ID` = o ID do projeto
2. Gerar o app: Actions > Gerar APK > Run workflow. O APK sai na página de releases (link acima).
3. **Virar administrador:** no Firebase, Firestore, coleção `admins`, documento com o **ID igual ao UID** da sua conta
   (o UID está em Authentication > Usuários).
4. **Regras do banco:** cole o arquivo `firebase/firestore.rules` do SoundBeat em Firestore > Regras > Publicar.

## Onde as coisas ficam no banco

- `contas/{uid}`: `email`, `ativa`, `dias`, `inicio`, `criadaEm`, `venceEm` (quando você põe prazo),
  `vistoEm` (última vez online), `minutosUso` (tempo total), `versao`, `aparelho`.
- `config/anuncios`: `gerais` (tela cheia), `cantos` (pequenos, no canto do vídeo), `parados`. `clientes/{id}`: `nome`, `anuncios`, `cantos`, `parados`, `aparelho`, `versao`, `tvs`, `vistoEm`. `anuncios/{id}`: `img`.
- Contas antigas, sem `dias`, valem como **vitalícias**. A coleção `chaves` antiga não é mais usada.
