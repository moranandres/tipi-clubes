---
name: TIPI 3.0
description: Sistema sobrio y técnico para la gestión de clubes de robótica y programación, con tema oscuro y claro según el sistema.
colors:
  fondo-oscuro: "oklch(15.9% 0.016 266.6)"
  superficie-oscuro: "oklch(21% 0.025 266.8)"
  superficie-alta-oscuro: "oklch(25.3% 0.032 265.9)"
  linea-oscuro: "oklch(31.9% 0.038 267.4)"
  tinta-oscuro: "oklch(94.5% 0.009 258.3)"
  tenue-oscuro: "oklch(65.5% 0.026 262.1)"
  acento-oscuro: "oklch(75.6% 0.132 242.1)"
  sobre-acento-oscuro: "oklch(15.9% 0.016 266.6)"
  exito-oscuro: "oklch(78.5% 0.134 160)"
  aviso-oscuro: "oklch(83.4% 0.141 85.4)"
  error-oscuro: "oklch(75.9% 0.144 26.1)"
  fondo-claro: "oklch(95.4% 0.005 258.3)"
  superficie-claro: "oklch(92.1% 0.008 260.7)"
  superficie-alta-claro: "oklch(89% 0.009 258.3)"
  linea-claro: "oklch(83.2% 0.014 262.4)"
  tinta-claro: "oklch(15.4% 0.005 264.4)"
  tenue-claro: "oklch(45.7% 0.014 269.4)"
  acento-claro: "oklch(45.5% 0.265 267.2)"
  sobre-acento-claro: "oklch(100% 0 0)"
  exito-claro: "oklch(46.7% 0.107 155.6)"
  aviso-claro: "oklch(47.1% 0.099 76.3)"
  error-claro: "oklch(50.1% 0.178 28.7)"
typography:
  display:
    fontFamily: "Instrument Sans, system-ui, sans-serif"
    fontSize: "clamp(2.5rem, 1.6rem + 2.4vw, 3.25rem)"
    fontWeight: 500
    lineHeight: 1.04
    letterSpacing: "-0.036em"
  headline:
    fontFamily: "Instrument Sans, system-ui, sans-serif"
    fontSize: "clamp(1.875rem, 1.4rem + 1.6vw, 2.5rem)"
    fontWeight: 500
    lineHeight: 1.1
    letterSpacing: "-0.028em"
  cifra:
    fontFamily: "Instrument Sans, system-ui, sans-serif"
    fontSize: "clamp(2rem, 1.5rem + 1.4vw, 2.75rem)"
    fontWeight: 500
    lineHeight: 1
    letterSpacing: "-0.03em"
    fontFeature: "\"tnum\", \"lnum\""
  title:
    fontFamily: "Instrument Sans, system-ui, sans-serif"
    fontSize: "1.875rem"
    fontWeight: 500
    letterSpacing: "-0.025em"
  title-seccion:
    fontFamily: "Instrument Sans, system-ui, sans-serif"
    fontSize: "1.125rem"
    fontWeight: 500
  body:
    fontFamily: "Instrument Sans, system-ui, sans-serif"
    fontSize: "0.9375rem"
    fontWeight: 400
  label:
    fontFamily: "Instrument Sans, system-ui, sans-serif"
    fontSize: "0.875rem"
    fontWeight: 400
  codigo:
    fontFamily: "DM Mono, ui-monospace, SFMono-Regular, Menlo, Consolas, monospace"
    fontSize: "0.875rem"
    fontWeight: 400
rounded:
  pieza: "14px"
  control: "10px"
spacing:
  contenedor: "1.5rem"
  pieza: "1rem"
  pieza-amplia: "1.25rem"
  celda: "0.75rem 1rem"
  control: "0.875rem"
components:
  boton-primario:
    backgroundColor: "{colors.acento-oscuro}"
    textColor: "{colors.sobre-acento-oscuro}"
    rounded: "{rounded.control}"
    height: "2.75rem"
    padding: "0 1.25rem"
  boton-secundario:
    backgroundColor: "{colors.superficie-oscuro}"
    textColor: "{colors.tinta-oscuro}"
    rounded: "{rounded.control}"
    height: "2.75rem"
    padding: "0 1.25rem"
  boton-peligro:
    backgroundColor: "{colors.superficie-alta-oscuro}"
    textColor: "{colors.error-oscuro}"
    rounded: "{rounded.control}"
    height: "2.75rem"
    padding: "0 1.25rem"
  campo:
    backgroundColor: "{colors.superficie-oscuro}"
    textColor: "{colors.tinta-oscuro}"
    rounded: "{rounded.control}"
    height: "3rem"
    padding: "0 0.875rem"
  tarjeta-metrica:
    backgroundColor: "{colors.superficie-oscuro}"
    textColor: "{colors.tinta-oscuro}"
    rounded: "{rounded.pieza}"
    padding: "{spacing.pieza}"
  menu-opcion:
    textColor: "{colors.tenue-oscuro}"
    rounded: "{rounded.control}"
    height: "2.5rem"
    padding: "0 0.75rem"
  menu-opcion-activa:
    backgroundColor: "{colors.superficie-alta-oscuro}"
    textColor: "{colors.tinta-oscuro}"
---

# Design System: TIPI 3.0

## Overview

**Creative North Star: "La bitácora técnica"**

El registro ordenado de un taller de robótica: neutros fríos, texto de alto contraste, un único acento azul y piezas suavemente redondeadas que agrupan la información sin adornarla. La marca vive en la precisión (cifras tabulares, códigos en monoespaciada, puntos de estado) y no en la decoración.

Los tokens viven en `web/src/app/globals.css`. El tema oscuro es `:root` y `[data-theme="dark"]`; el claro es `[data-theme="light"]`; `next-themes` usa `attribute="data-theme"` y `defaultTheme="system"`. Ambos temas comparten nombres (`--fondo`, `--superficie`, `--superficie-alta`, `--linea`, `--tinta`, `--tenue`, `--acento`, `--sobre-acento`, `--exito`, `--aviso`, `--error`, `--sombra`); en el frontmatter llevan el sufijo `-oscuro` o `-claro`.

El portal es denso: filas compactas, tablas en escritorio y tarjetas en móvil, movimiento mínimo. La landing tiene más aire y titulares grandes con el mismo vocabulario.

**Key Characteristics:**
- Tema oscuro y claro según el sistema.
- Un solo acento azul para acción, foco, selección y opción activa.
- Profundidad por capas tonales, casi sin sombras.
- Instrument Sans para el texto; DM Mono solo para códigos.
- Estado con punto de color de 6 px más texto.

## Colors

Neutros de matiz azulado con un acento azul y tres colores de estado.

### Primary
- **Azul de taller** (`--acento`): botón primario, anillo de foco de 2px con separación de 3px, ficha marcada, ícono de la opción activa y selección de texto.
- **Tinta sobre acento** (`--sobre-acento`): texto e íconos sobre el acento.

### Neutral
- **Fondo** (`--fondo`): lienzo, menú lateral y cajón móvil.
- **Superficie** (`--superficie`): tarjetas, tablas, campos, botón secundario y hover del menú.
- **Superficie alta** (`--superficie-alta`): hover de tarjetas, opción activa, ficha marcada, botón elevado y esqueletos.
- **Línea** (`--linea`): bordes de campos, separadores y barra de desplazamiento.
- **Tinta** (`--tinta`) y **Tenue** (`--tenue`): texto principal y secundario.

### Estados
- **Éxito**, **Aviso** y **Error** (`--exito`, `--aviso`, `--error`): puntos de estado, mensajes y borde de campo inválido.

### Named Rules
**The One Accent Rule.** El azul `--acento` es el único color de marca y se reserva para acción, foco y selección.

**The Paired Theme Rule.** Todo color sale de un token que existe en los dos temas; no hay colores literales en componentes.

## Typography

**Body Font:** Instrument Sans (`--fuente-texto`, eje `wdth`)
**Label/Mono Font:** DM Mono (`--fuente-mono`, pesos 400 y 500)

**Character:** Sans técnica, titulares en peso 500 y `font-stretch: 96%`; la monoespaciada solo marca códigos.

### Hierarchy
- **Display** (`--text-titular`): titular de la landing.
- **Headline** (`--text-seccion`): secciones de la landing, acceso y verificación.
- **Cifra** (`--text-cifra`): números destacados de la landing.
- **Title**: título de página del portal; **Title de sección**: bloques del portal.
- **Body**: texto del portal; los campos usan 1rem.
- **Label**: encabezados de columna, términos y ayudas, en `--tenue`.
- **Código**: códigos `EST-`, de certificado y el "3.0" de la marca.

### Named Rules
**The Tabular Figures Rule.** Toda cifra comparable usa la utilidad `cifras` (`tabular-nums lining-nums`) con Instrument Sans.

**The Mono Is For Codes Rule.** DM Mono solo identifica códigos.

## Layout

- Landing: contenedor de 1200px con margen lateral de 1.5rem (`contenedor`).
- Portal: menú lateral de 17rem desde `lg`, cajón de `min(20rem, 86vw)` en móvil, encabezado fijo de 4rem con `--fondo` al 85 % y desenfoque, margen de contenido de 0.75rem, 1.5rem (`sm`) y 2.5rem (`lg`).
- Puntos de corte por defecto de Tailwind; las tablas aparecen desde `lg` y debajo cada fila es una tarjeta.
- Controles táctiles del encabezado de 2.75rem.

## Elevation & Depth

Plano por capas tonales: `--fondo`, `--superficie`, `--superficie-alta`. La única sombra es `--sombra` (`shadow-pieza`), reservada a las piezas superpuestas de la landing.

### Named Rules
**The Tonal Step Rule.** Una pieza se separa de su fondo subiendo un escalón tonal, no con sombra.

## Shapes

Dos radios: `--radius-pieza` para tarjetas, tablas y fichas, y `--radius-control` para botones, campos y opciones de menú. Bordes de 1px en `--linea` solo en campos y separadores. Puntos de estado circulares de 6 px.

## Components

### Buttons
- Tamaños compacto (2.25rem), normal (2.75rem) y grande (3.5rem, 4rem desde `lg`), peso 500.
- Variantes: primario (acento, hover al 90 %), secundario (superficie), elevado (superficie alta) y peligro (superficie alta con texto de error).
- Escala a 0.97 al presionar en 150 ms; en carga muestra un indicador giratorio y "Procesando" con `aria-busy`.

### Cards / Containers
- Fondo `--superficie`, sin borde ni sombra, relleno de 1rem (1.25rem desde `sm`); hover `--superficie-alta` si es enlace. Las fichas marcadas toman borde `--acento`.

### Inputs / Fields
- Etiqueta encima; campo de 3rem con borde `--linea`; foco con borde y anillo `--acento`; error con borde y mensaje `--error`; deshabilitado al 55 %.

### Navigation
- Menú por secciones con títulos de 0.75rem en `--tenue`; opciones de 2.5rem con ícono de 18px. Activa: fondo `--superficie-alta`, texto en peso 500 e ícono `--acento`, con `aria-current="page"`. En móvil, el mismo menú en un `dialog` con clase `cajon`.

### Tablas
- Dentro de una pieza `--superficie`, encabezados en `--tenue`, filas separadas por `--linea`; en móvil, tarjetas con pares término y valor.

## Do's and Don'ts

### Do:
- **Do** tomar todo color de los tokens de `globals.css` y revisar ambos temas.
- **Do** usar `--ease-salida` para interacción, `--ease-movimiento` para desplazamientos y `--ease-cajon` para el cajón, con transiciones de 140 ms a 280 ms.
- **Do** dar a todo movimiento su versión con `prefers-reduced-motion`.
- **Do** mostrar estado con punto de color más texto.

### Don't:
- **Don't** cambiar la paleta ni las fuentes.
- **Don't** animar tablas, filtros ni tareas repetitivas.
- **Don't** usar degradados ni brillos decorativos, ilustraciones infantiles ni plantillas genéricas de panel administrativo.
- **Don't** mostrar fotos o nombres de menores como recurso visual.
- **Don't** añadir sombras para separar piezas del portal.
