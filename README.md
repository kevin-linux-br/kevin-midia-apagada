# Kevin Mídia Apagada 🗑️📷

Aplicativo Android gratuito, **sem propaganda e sem conta**, para
**recuperar foto apagada, vídeo apagado e áudio apagado** que ainda têm
**cópia escondida** no celular — ou para **apagar pra sempre** essas
cópias, de verdade. Em português, inglês e espanhol simples.

Apagou uma foto do WhatsApp, da galeria ou de outro aplicativo e ela
sumiu? Muitas vezes sobra uma cópia escondida: **miniatura escondida**,
cópia de aplicativo, foto na lixeira, arquivo órfão sem extensão, foto
escondida em pasta `.nomedia` ou dentro de arquivo de miniaturas
(`thumbdata`). O Kevin Mídia Apagada caça essas cópias sobreviventes,
mostra tudo numa grade com pré-visualização, tamanho e data, e você
decide: **recuperar** para uma pasta normal ou **apagar pra sempre**,
com sobrescrita antes de excluir quando o Android deixa.

**Versão atual: 2.0** (Android 8.0 / API 26 ou mais novo).

## Telas

<p>
  <img src="IMG-20261228-WA1906.jpg" alt="Tela inicial do Kevin Mídia Apagada: recuperar foto, vídeo e áudio apagados" width="180">
  <img src="IMG-20261228-WA8551.jpg" alt="Cópias escondidas achadas: miniatura, órfã e escondida" width="180">
  <img src="IMG-20261228-WA9411.jpg" alt="Fotos apagadas selecionadas para recuperar ou apagar pra sempre" width="180">
  <img src="IMG-20261228-WA0847.jpg" alt="Cópias recuperadas para a pasta Recuperadas" width="180">
  <img src="IMG-20261228-WA2458.jpg" alt="Confirmação de apagar pra sempre com aviso honesto" width="180">
  <img src="IMG-20261228-WA9585.jpg" alt="Rebusca zerada depois de apagar pra sempre" width="180">
</p>

As telas acima usam imagens fictícias de teste, sem foto de ninguém.

## O que ele acha

- **Lixeira** da galeria e do sistema (por cerca de 30 dias).
- **Miniatura escondida** órfã e foto embutida dentro de arquivo de
  miniaturas (`thumbdata`, `.dat`), escavada pela assinatura real do
  arquivo — foto, vídeo e áudio são reconhecidos pelo conteúdo, não só
  pela extensão.
- **Cópia de aplicativo**: cópias que WhatsApp, Telegram, Instagram e
  outros aplicativos guardam nas pastas deles, inclusive foto apagada
  do WhatsApp que continuou na pasta de mídia.
- **Escondida**: pasta `.nomedia`, `LOST.DIR` e arquivo sem extensão.
- **Órfã**: cópia que ficou sem o arquivo original.

Cada achado ganha um selo de origem (Lixeira, Miniatura, Cópia de app,
Escondida, Órfã), com pré-visualização, tamanho e data. Dá para
filtrar por origem e por tipo (foto, vídeo, áudio), buscar pelo nome,
ordenar, ver duplicadas e rolar rápido com a régua lateral arrastável,
mesmo com milhares de achados, sem travar.

## Recuperar ou apagar pra sempre

- **Recuperar selecionadas**: copia os achados para uma pasta normal de
  recuperadas, sem apagar o original e sem sobrescrever arquivo que já
  existe. Barra de progresso com contador e porcentagem.
- **Apagar pra sempre**: só apaga item **achado na lista e
  selecionado**, conferido de novo na hora — arquivo normal do celular
  fora da seleção nunca entra. A confirmação mostra quantidade,
  tamanho total e a quebra por origem, e avisa que **não tem volta**.
  Quando o Android deixa, o arquivo é sobrescrito (zeros e bytes
  aleatórios), truncado e excluído. Foto escondida dentro de arquivo
  de miniaturas é neutralizada no lugar e conferida de novo, para não
  sobrar pedaço escavável na busca seguinte.

## Limite honesto (leia antes de baixar)

No Android moderno, foto apagada de vez da memória interna **quase
nunca volta**: a criptografia por arquivo, o TRIM e a falta de leitura
bruta sem root destroem o original. Quem promete "deep scan" milagroso
geralmente mostra miniatura ou cache como se fosse o original.

Este aplicativo **não faz milagre e não inventa**: ele caça as cópias
que sobreviveram (lixeira, miniatura escondida, cópia de aplicativo,
órfã). Se nenhuma cópia sobrou, ele mostra zero achados — com
honestidade. Também não apaga cópia na nuvem, em outro aparelho nem na
conversa de quem mandou, e não impede outro aplicativo de criar uma
cópia nova depois.

## Privacidade e permissões

- **Sem propaganda, sem conta, sem cadastro, sem rastreamento.**
- **Sem internet**: o aplicativo não pede permissão de internet e nada
  sai do celular.
- Permissões pedidas, e só estas: ler fotos, vídeos e áudios
  (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`; em
  Android antigo, `READ_EXTERNAL_STORAGE`) e, para a busca profunda e
  para apagar cópia de outro aplicativo, **acesso a todos os arquivos**
  (`MANAGE_EXTERNAL_STORAGE`), que você liga na configuração do
  Android só se quiser. Sem essa permissão, o aplicativo explica em
  português simples o que falta e pede a confirmação de exclusão do
  próprio Android quando ela existe — nunca conta como apagado o que
  não apagou de verdade.

## Idiomas

Português, inglês e espanhol completos. Abre em português na primeira
vez; o botão 🇧🇷 PT / 🇺🇸 EN / 🇪🇸 ES no título troca o idioma e a
escolha fica salva. Nome dentro do aplicativo: Kevin Mídia Apagada /
Kevin Deleted Media / Kevin Medios Borrados.

## Instalar

Baixe o APK da página de *Releases* do repositório e abra no Android.
Como é um aplicativo fora da Play Store, o Android vai pedir para
permitir a instalação a partir do navegador ou gerenciador de arquivos
usado.

Requisitos: Android 8.0 (API 26) ou mais novo. Não precisa de root.

## Compilar

Android nativo em Java, sem Gradle e sem biblioteca externa. Precisa de
JDK 17+ e Android SDK com build-tools 35.0.0 e plataforma android-35.

```bash
./build.sh
```

Sem chave de assinatura, o script gera o APK não assinado (não
instala). Para gerar o APK instalável — e para instalar por cima de
uma versão anterior mantendo os dados, usando **a mesma chave** dela:

```bash
KEYSTORE=/caminho/privado/kevin-midia-apagada.keystore \
KEYSTORE_PASS='senha-da-chave' \
./build.sh
```

A chave privada e as senhas nunca ficam no repositório.

## A história, sem maquiagem

O dono deste projeto não sabe programar. Não tem noção nenhuma de
código — e mesmo assim este projeto existe. Foi assim:

A **ideia foi dele**: um programa no celular que achasse de verdade o
que sobrou de foto, vídeo e áudio apagados, sem propaganda, sem conta
e sem promessa falsa — e que também apagasse essas cópias pra sempre
quando a pessoa quisesse limpar o celular.

A **construção foi em parceria com o Kevin**, um assistente de IA
chamado Muse. O Kevin escreveu o código; o dono do projeto testou tudo
no celular de verdade, mandou print do que travou, do que ficou
confuso e do que ele queria diferente — e o Kevin corrigia. Foi versão
após versão, um orientando e o outro construindo, até chegar nesta
2.0, testada em dois celulares diferentes.

Ninguém aqui finge ser programador. Contamos a história do jeito que
ela aconteceu porque é verdade — e porque ela pode animar outras
pessoas: hoje dá para tirar uma ideia do papel mesmo sem saber
programar, testar com as próprias mãos e depois abrir o projeto para
a comunidade melhorar junto. Ajuda é bem-vinda: abra uma issue ou
mande um pull request.

## Licença

[MIT](LICENSE) — use, copie, modifique e distribua, mantendo o aviso
de copyright. O programa é entregue como está, sem garantia. Apagar
pra sempre não tem volta: confira a seleção antes de confirmar.

Palavras-chave: recuperar foto apagada, recuperar vídeo apagado,
recuperar áudio apagado, foto apagada do WhatsApp, miniatura
escondida, cópia escondida, apagar foto pra sempre, limpar cópia
escondida, lixeira do Android, foto órfã, thumbdata, sem propaganda,
sem conta, Android sem root.

---

## English

**Kevin Deleted Media** is a free Android app with **no ads and no
account** to **recover deleted photos, deleted videos and deleted
audio** that still have a **hidden copy** on the phone — or to
**delete those copies forever**, for real. In simple Portuguese,
English and Spanish.

Deleted a WhatsApp photo, a gallery photo or media from another app?
A hidden copy often survives: a **hidden thumbnail**, an app copy, a
photo in the trash, an orphan file with no extension, a photo hidden
in a `.nomedia` folder or embedded inside a thumbnail cache file
(`thumbdata`). Kevin Deleted Media hunts those surviving copies,
shows them in a grid with preview, size and date, and you decide:
**recover** them to a normal folder or **delete forever**, overwriting
before erasing whenever Android allows it.

**Honest limit:** on modern Android, a photo permanently deleted from
internal storage almost never comes back — per-file encryption, TRIM
and no raw access without root destroy the original. Apps promising a
miraculous "deep scan" usually show a thumbnail or cache as if it
were the original. This app does no magic and invents nothing: it
finds the copies that survived (trash, hidden thumbnail, app copy,
orphan). If no copy survived, it honestly shows zero results. It also
cannot delete copies in the cloud, on another device or in the
sender's chat.

- **Delete forever** only touches items found in the list and
  selected by you, re-checked at delete time — normal files outside
  the selection are never touched. Confirmation shows count, total
  size and origin breakdown, and warns there is no undo.
- **No ads, no account, no tracking, no internet permission** —
  nothing leaves the phone. Permissions are only media reading and,
  optionally, all-files access for the deep search and for deleting
  other apps' copies, which you enable in Android settings only if
  you want to.
- Fast scroll ruler, filters by origin and type (photo, video,
  audio), search by name, duplicates, progress bar with counter.
- Opens in Portuguese the first time; the 🇧🇷 PT / 🇺🇸 EN / 🇪🇸 ES
  button switches language and the choice is saved.
- Android 8.0+ (API 26), no root needed. MIT license, no warranty.

Screenshots use fictional test images:
[opening screen](IMG-20261228-WA1906.jpg),
[hidden copies found](IMG-20261228-WA8551.jpg),
[selected items](IMG-20261228-WA9411.jpg),
[recovered copies](IMG-20261228-WA0847.jpg),
[delete forever confirmation](IMG-20261228-WA2458.jpg),
[zero results on re-search](IMG-20261228-WA9585.jpg).

Keywords: recover deleted photos, recover deleted videos, recover
deleted audio, deleted WhatsApp photo recovery, hidden thumbnail,
hidden copy, delete photo forever, permanently delete photos, Android
trash recovery, orphan photo, thumbdata, no ads, no account, Android
no root.

## Español

**Kevin Medios Borrados** es una aplicación Android gratuita, **sin
anuncios y sin cuenta**, para **recuperar fotos borradas, videos
borrados y audios borrados** que todavía tienen una **copia oculta**
en el teléfono — o para **borrar esas copias para siempre**, de
verdad. En portugués, inglés y español simples.

¿Borraste una foto de WhatsApp, de la galería o de otra aplicación?
Muchas veces sobrevive una copia oculta: una **miniatura oculta**, una
copia de aplicación, una foto en la papelera, un archivo huérfano sin
extensión, una foto escondida en una carpeta `.nomedia` o dentro de
un archivo de miniaturas (`thumbdata`). Kevin Medios Borrados caza
esas copias sobrevivientes, las muestra en una cuadrícula con vista
previa, tamaño y fecha, y tú decides: **recuperarlas** a una carpeta
normal o **borrarlas para siempre**, sobrescribiendo antes de
eliminar cuando Android lo permite.

**Límite honesto:** en el Android moderno, una foto borrada
definitivamente de la memoria interna casi nunca vuelve — el cifrado
por archivo, el TRIM y la falta de acceso bruto sin root destruyen el
original. Las aplicaciones que prometen un "deep scan" milagroso
suelen mostrar una miniatura o caché como si fuera el original. Esta
aplicación no hace magia ni inventa nada: encuentra las copias que
sobrevivieron (papelera, miniatura oculta, copia de aplicación,
huérfana). Si ninguna copia sobrevivió, muestra cero resultados con
honestidad. Tampoco borra copias en la nube, en otro aparato ni en el
chat de quien envió.

- **Borrar para siempre** solo toca elementos encontrados en la lista
  y seleccionados por ti, verificados de nuevo al borrar — los
  archivos normales fuera de la selección nunca se tocan. La
  confirmación muestra cantidad, tamaño total y detalle por origen, y
  avisa que no hay vuelta atrás.
- **Sin anuncios, sin cuenta, sin rastreo y sin permiso de
  internet** — nada sale del teléfono. Los permisos son solo lectura
  de medios y, opcionalmente, acceso a todos los archivos para la
  búsqueda profunda y para borrar copias de otras aplicaciones, que
  activas en la configuración de Android solo si quieres.
- Regla de desplazamiento rápido, filtros por origen y tipo (foto,
  video, audio), búsqueda por nombre, duplicados, barra de progreso
  con contador.
- Abre en portugués la primera vez; el botón 🇧🇷 PT / 🇺🇸 EN / 🇪🇸 ES
  cambia el idioma y la elección queda guardada.
- Android 8.0+ (API 26), sin root. Licencia MIT, sin garantía.

Las capturas usan imágenes ficticias de prueba:
[pantalla inicial](IMG-20261228-WA1906.jpg),
[copias ocultas encontradas](IMG-20261228-WA8551.jpg),
[elementos seleccionados](IMG-20261228-WA9411.jpg),
[copias recuperadas](IMG-20261228-WA0847.jpg),
[confirmación de borrar para siempre](IMG-20261228-WA2458.jpg),
[cero resultados al buscar de nuevo](IMG-20261228-WA9585.jpg).

Palabras clave: recuperar fotos borradas, recuperar videos borrados,
recuperar audios borrados, foto borrada de WhatsApp, miniatura
oculta, copia oculta, borrar foto para siempre, eliminar fotos
definitivamente, papelera de Android, foto huérfana, thumbdata, sin
anuncios, sin cuenta, Android sin root.
