# Credits

## Film colour tables: CC BY-SA 4.0

The files in `app/src/main/assets/films/*.film` are adapted from film LUTs collected at
[github.com/cyangraphics/clut](https://github.com/cyangraphics/clut):

- **Pat David**: colour negative, slide, instant, and black and white films
- **Juan Melara**: Kodak 2383 (`CINE_PRINT.film`)

Changes: softened, smoothed, resized to 33 steps per colour and stored in a smaller format (`tools/bake_films.py`).

These files, changed or not, are licensed under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). If you share them or your
own version of them, name the authors above, say what you changed and keep this licence. The MIT licence of the code does not cover them.

Film names only say which film a table imitates. The makers of the films are not involved with this project and don't endorse it.

"Night 800T" is this app's own recipe and part of the code.
