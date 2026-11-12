package pt.graveto.calc

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.widget.ImageView

/**
 * CatGlyphs — ícones das categorias DESENHADOS EM CÓDIGO (sem imagens).
 *
 * Cada ícone é uma pequena string de operações numa grelha 24x24 (retas, círculos,
 * retângulos arredondados, polígonos). O Path é construído UMA vez por ícone e
 * guardado em cache; desenhar é só percorrer a lista — muito leve, nítido em
 * qualquer tamanho e sem decodificar bitmaps/vetores.
 *
 * Operações (separadas por «;»):
 *   Y x y x y ...   polilinha aberta (traço)      Z ...  polígono fechado (traço)
 *   G x y x y ...   polígono cheio                 C cx cy r  círculo cheio
 *   O cx cy r       círculo (contorno)             L x1 y1 x2 y2  linha
 *   R l t r b rad   retângulo arredondado (contorno)   F ...  idem, cheio
 *
 * COMPATIBILIDADE: a base de dados guarda o ícone como INT. Os ints antigos são
 * ids de R.drawable.ic_cat_* (os XML continuam no projeto só para manter esses ids
 * estáveis e para as migrações — já NÃO são desenhados). Os ícones novos usam
 * chaves pequenas (9001+), que nunca colidem com ids de recursos (>= 0x7f000000).
 * NÃO apagar os XML de res/drawable nem as dependências do build sem antes
 * migrar a base: mexer no conjunto de drawables desloca os ids guardados.
 */
internal object CatGlyphs {
    // chaves estáveis dos ícones novos (extras)
    const val CAR = 9001
    const val SCOOTER = 9002
    const val BOAT = 9003
    const val FUEL = 9004
    const val GIFT = 9005
    const val PHONE = 9006
    const val BED = 9007
    const val BEER = 9008
    // biblioteca expandida (08-11): 24 ícones novos, também desenhados em código
    const val GYM = 9009
    const val BOOK = 9010
    const val MUSIC = 9011
    const val FILM = 9012
    const val PILL = 9013
    const val HEART = 9014
    const val PAW = 9015
    const val HAMMER = 9016
    const val SCISSORS = 9017
    const val UMBRELLA = 9018
    const val SUN = 9019
    const val MOUNTAIN = 9020
    const val BIKE = 9021
    const val TRAIN = 9022
    const val CARD = 9023
    const val WALLET = 9024
    const val BRIEFCASE = 9025
    const val LAPTOP = 9026
    const val GAMEPAD = 9027
    const val STORE = 9028
    const val TOOTH = 9029
    const val MARTINI = 9030
    const val ICECREAM = 9031
    const val WIFI = 9032
    // temas (08-11): finanças, casa, saúde, comida
    const val COINS = 9033
    const val BANK = 9034
    const val PIGGY = 9035
    const val HOSPITAL = 9036
    const val BULB = 9037
    const val KEY = 9038
    const val PIZZA = 9039
    // ferramenta (fora do seletor): caixote do «apagar» no Histórico
    const val TRASH = 9101

    private const val G_CART = "Y 2.5 3.5 5 3.5 7.2 15 18.3 15 20.2 7 6 7;C 9 19.6 1.5;C 17 19.6 1.5"
    private const val G_FOOD = "Y 3.5 11.5 20.5 11.5;Y 20.5 11.5 20.31 12.91 19.77 14.27 18.88 15.5 17.69 16.55 16.25 17.39 14.63 17.97 12.89 18.26 11.11 18.26 9.37 17.97 7.75 17.39 6.31 16.55 5.12 15.5 4.23 14.27 3.69 12.91 3.5 11.5;L 8.5 20.5 15.5 20.5;Y 9 7.8 8.83 7.44 8.7 7.08 8.62 6.72 8.6 6.36 8.62 6 8.7 5.64 8.82 5.28 9 4.92 9.22 4.56 9.5 4.2;Y 13 7.8 12.83 7.44 12.7 7.08 12.62 6.72 12.6 6.36 12.62 6 12.7 5.64 12.82 5.28 13 4.92 13.22 4.56 13.5 4.2;Y 17 7.8 16.83 7.44 16.7 7.08 16.62 6.72 16.6 6.36 16.62 6 16.7 5.64 16.83 5.28 17 4.92 17.23 4.56 17.5 4.2"
    private const val G_HYGIENE = "R 6 10.5 18 21.5 3;Y 12 10.5 12 6;Y 8.8 6 15.2 6 17.6 7.8;O 10.4 16.2 1.3;C 14.2 17.8 0.95"
    private const val G_HEALTH = "Z 12 20.5 9.92 18.89 8.17 17.32 6.73 15.79 5.61 14.31 4.77 12.9 4.23 11.55 3.95 10.28 3.93 9.09 4.15 7.98 4.62 6.98 5.3 6.08 6.2 5.3 7.1 4.75 7.98 4.45 8.83 4.39 9.62 4.54 10.36 4.89 11.01 5.43 11.56 6.14 12 7 12.44 6.14 12.99 5.43 13.64 4.89 14.38 4.54 15.17 4.39 16.02 4.45 16.9 4.75 17.8 5.3 18.7 6.08 19.38 6.98 19.85 7.98 20.07 9.09 20.05 10.28 19.77 11.55 19.23 12.9 18.39 14.31 17.27 15.79 15.83 17.32 14.08 18.89 12 20.5;L 12 9 12 14.5;L 9.25 11.75 14.75 11.75"
    private const val G_SHIRT = "Z 8.5 3.5 3 6.5 5 11 7.5 9.8 7.5 20.5 16.5 20.5 16.5 9.8 19 11 21 6.5 15.5 3.5;Y 15.5 3.5 15.23 4.84 14.47 5.97 13.34 6.73 12 7 10.66 6.73 9.53 5.97 8.77 4.84 8.5 3.5"
    private const val G_HOME = "Y 3 11 12 3.5 21 11;Y 5.5 9.5 5.5 20.5 18.5 20.5 18.5 9.5;Y 10 20.5 10 14.5 14 14.5 14 20.5"
    private const val G_BUS = "R 4.5 3.5 19.5 18 3;L 4.5 11 19.5 11;C 8.2 14.6 1;C 15.8 14.6 1;L 7 18 7 20.5;L 17 18 17 20.5"
    private const val G_PLANE = "Z 12 2.5 14 4.5 14 9.5 21.5 14 21.5 16.3 14 13.8 14 18.2 16.3 20 16.3 21.5 12 20.3 7.7 21.5 7.7 20 10 18.2 10 13.8 2.5 16.3 2.5 14 10 9.5 10 4.5"
    private const val G_BAG = "Z 5 7.5 19 7.5 20 20.5 4 20.5;Y 15.6 8.5 15.42 7.39 14.91 6.38 14.12 5.59 13.11 5.08 12 4.9 10.89 5.08 9.88 5.59 9.09 6.38 8.58 7.39 8.4 8.5"
    private const val G_COFFEE = "Y 4.5 8.5 16.5 8.5 16.5 14;Y 4.5 8.5 4.5 14;Y 16.5 14 16.21 15.85 15.35 17.53 14.03 18.85 12.35 19.71 10.5 20 8.65 19.71 6.97 18.85 5.65 17.53 4.79 15.85 4.5 14;Y 16.5 10 19 10 20.5 11.5 20.5 13 19 14.5 16.2 14.5;L 5 21 16 21;Y 8 5.8 7.82 5.54 7.68 5.27 7.58 5 7.52 4.73 7.5 4.45 7.52 4.17 7.58 3.88 7.68 3.59 7.82 3.3 8 3;Y 12 5.8 11.82 5.54 11.68 5.27 11.58 5 11.52 4.73 11.5 4.45 11.52 4.17 11.58 3.88 11.68 3.59 11.82 3.3 12 3"
    private const val G_DRINK = "Z 5.5 7 18.5 7 16.8 20.5 7.2 20.5;L 6.2 12.5 17.8 12.5;Y 14 7 16 2.5 18.5 2.5"
    private const val G_STAR = "Z 12 3.1 14.47 9.2 21.04 9.66 15.99 13.9 17.58 20.29 12 16.8 6.42 20.29 8.01 13.9 2.96 9.66 9.53 9.2"
    private const val G_CAMERA = "Z 3 8 7.5 8 9 5.5 15 5.5 16.5 8 21 8 21 19 3 19;O 12 13 3.6"
    private const val G_RECEIPT = "Z 5.5 2.8 18.5 2.8 18.5 21.2 16 19.4 14 21.2 12 19.4 10 21.2 8 19.4 5.5 21.2;L 8.8 8 15.2 8;L 8.8 12 15.2 12;L 8.8 16 12.5 16"
    private const val G_WASH = "R 4.5 2.8 19.5 21.2 2.5;L 4.5 7.8 19.5 7.8;O 12 14.5 4.2;C 7.8 5.3 0.8;C 10.8 5.3 0.8"
    private const val G_TAG = "Z 3 3.5 11.5 3.5 21 13 13 21 3 11.5;O 7.6 8 1.3"
    private const val G_TICKET = "Z 3 6.5 21 6.5 21 10 19.2 12 21 14 21 17.5 3 17.5 3 14 4.8 12 3 10;L 14.5 8.2 14.5 9.6;L 14.5 11.3 14.5 12.7;L 14.5 14.4 14.5 15.8"
    private const val G_PLATE = "Y 7 3 7 9;Y 4.5 3 4.5 8.2 5.4 9.4 8.6 9.4 9.5 8.2 9.5 3;L 7 9.4 7 21;Y 16.5 21 16.5 3 19.8 6.5 19.8 12.5 16.5 12.5"
    private const val G_EXCHANGE = "Y 4 8 19.5 8;Y 16 4.5 19.7 8 16 11.5;Y 20 16 4.5 16;Y 8 12.5 4.3 16 8 19.5"
    private const val G_PENCIL = "Z 15.5 4.2 19.8 8.5 8.5 19.8 3.8 20.2 4.2 15.5;L 13 6.7 17.3 11"
    private const val G_PLUS = "L 12 5 12 19;L 5 12 19 12"
    private const val G_GRID = "R 4 4 10.6 10.6 1.8;R 13.4 4 20 10.6 1.8;R 4 13.4 10.6 20 1.8;R 13.4 13.4 20 20 1.8"
    private const val G_CAR = "Y 3 16.5 3 12 5.2 7 18.8 7 21 12 21 16.5;Z 3 12 21 12 21 16.5 3 16.5;L 3.5 12 20.5 12;C 7.5 16.5 2;C 16.5 16.5 2;L 10 4.2 14 4.2"
    private const val G_SCOOTER = "O 5.5 17 3;O 18.5 17 3;Y 5.5 17 9.5 17 13 9.5 16.5 9.5 18.5 17;Y 14.2 5 16.5 5 16.5 9.5;Y 8 12.5 11.5 12.5"
    private const val G_BOAT = "Z 3 14 21 14 18.3 19.5 5.7 19.5;Y 12 3.5 12 14;Z 12 4.8 18 12.2 12 12.2;Y 9.8 8.5 6.5 12.2 9.8 12.2"
    private const val G_FUEL = "R 4.5 3.5 14.5 20.5 2;L 3 20.5 16 20.5;R 7 6.5 12 11.5 0.8;Y 14.5 8 17.5 8 19.5 10 19.5 16.5 18.2 18 16.8 16.5 16.8 12.5"
    private const val G_GIFT = "R 4 10 20 20.5 1.8;R 3 6.8 21 10 1.4;L 12 6.8 12 20.5;Y 12 6.8 10.92 6.75 9.93 6.62 9.06 6.39 8.32 6.07 7.75 5.68 7.36 5.2 7.17 4.64 7.2 4 7.53 3.58 8.03 3.37 8.67 3.37 9.38 3.6 10.11 4.05 10.83 4.73 11.47 5.65 12 6.8;Y 12 6.8 13.08 6.75 14.07 6.62 14.94 6.39 15.67 6.07 16.25 5.68 16.64 5.2 16.83 4.64 16.8 4 16.47 3.58 15.97 3.37 15.33 3.37 14.62 3.6 13.89 4.05 13.17 4.73 12.53 5.65 12 6.8"
    private const val G_PHONE = "R 6.5 2.5 17.5 21.5 2.6;L 10.5 5.6 13.5 5.6;C 12 18.6 1"
    private const val G_BED = "L 3 5 3 20;L 3 16 21 16;L 21 16 21 20;Y 3 12 21 12 21 16;R 5.5 7.8 10.5 12 1.6"
    private const val G_GYM = "L 8 12 16 12;R 4.5 7 8 17 1.4;R 16 7 19.5 17 1.4;L 2.5 10 2.5 14;L 21.5 10 21.5 14"
    private const val G_BOOK = "Y 12 6.8 8 4.8 3.5 5.6 3.5 18.6 8 17.8 12 20;Y 12 6.8 16 4.8 20.5 5.6 20.5 18.6 16 17.8 12 20;L 12 6.8 12 20"
    private const val G_MUSIC = "Y 9 17.5 9 5.5 19 3.5 19 15.5;L 9 9.5 19 7.5;O 6.6 17.8 2.6;O 16.6 15.8 2.6"
    private const val G_FILM = "R 3.5 10 20.5 20.5 2;Z 3.5 6 20.5 6 20.5 10 3.5 10;L 8.5 6 6.5 10;L 13.5 6 11.5 10;L 18.5 6 16.5 10"
    private const val G_PILL = "Z 11.17 18.77 18.77 11.17 19.68 9.81 20 8.2 19.68 6.59 18.77 5.23 17.41 4.32 15.8 4 14.19 4.32 12.83 5.23 5.23 12.83 4.32 14.19 4 15.8 4.32 17.41 5.23 18.77 6.59 19.68 8.2 20 9.81 19.68 11.17 18.77;L 9.2 9.2 14.8 14.8"
    private const val G_HEART = "Z 12 20.5 9.92 18.89 8.17 17.32 6.73 15.79 5.61 14.31 4.77 12.9 4.23 11.55 3.95 10.28 3.93 9.09 4.15 7.98 4.62 6.98 5.3 6.08 6.2 5.3 7.1 4.75 7.98 4.45 8.83 4.39 9.62 4.54 10.36 4.89 11.01 5.43 11.56 6.14 12 7 12.44 6.14 12.99 5.43 13.64 4.89 14.38 4.54 15.17 4.39 16.02 4.45 16.9 4.75 17.8 5.3 18.7 6.08 19.38 6.98 19.85 7.98 20.07 9.09 20.05 10.28 19.77 11.55 19.23 12.9 18.39 14.31 17.27 15.79 15.83 17.32 14.08 18.89 12 20.5"
    private const val G_PAW = "C 6.8 10.2 1.8;C 10.4 6.2 1.9;C 15 6.2 1.9;C 18.6 10.2 1.8;Z 12 11.2 10.88 11.35 9.82 11.77 8.85 12.43 8.03 13.29 7.4 14.31 7.02 15.46 6.94 16.7 7.2 18 7.78 18.92 8.49 19.38 9.3 19.5 10.18 19.42 11.09 19.28 12 19.2 12.91 19.28 13.82 19.42 14.7 19.5 15.51 19.38 16.22 18.92 16.8 18 17.06 16.7 16.98 15.46 16.6 14.31 15.97 13.29 15.15 12.43 14.18 11.77 13.12 11.35 12 11.2"
    private const val G_HAMMER = "L 4.8 19.6 13.6 10.8;Z 11.2 3.6 20.4 12.8 17.2 16 8 6.8"
    private const val G_SCISSORS = "O 6.8 17.6 2.7;O 17.2 17.6 2.7;L 8.8 15.7 18.5 3.8;L 15.2 15.7 5.5 3.8"
    private const val G_UMBRELLA = "Z 3 12 3.31 9.67 4.21 7.5 5.64 5.64 7.5 4.21 9.67 3.31 12 3 14.33 3.31 16.5 4.21 18.36 5.64 19.79 7.5 20.69 9.67 21 12;Y 12 12 12 18.6;Y 12 18.6 11.73 19.6 11 20.33 10 20.6 9 20.33 8.27 19.6 8 18.6"
    private const val G_SUN = "O 12 12 4.2;L 12 2.5 12 5;L 12 19 12 21.5;L 2.5 12 5 12;L 19 12 21.5 12;L 5.3 5.3 7.1 7.1;L 16.9 16.9 18.7 18.7;L 5.3 18.7 7.1 16.9;L 16.9 7.1 18.7 5.3"
    private const val G_MOUNTAIN = "Z 2.5 19.5 9 7.5 13 14.2 15.5 10.5 21.5 19.5"
    private const val G_BIKE = "O 5.6 16 3.6;O 18.4 16 3.6;Y 5.6 16 10 9.4 16 9.4 18.4 16;Y 10 9.4 12.6 16 5.6 16;Y 14.2 6.2 16.8 6.2 16 9.4;L 8.4 8 11.4 8"
    private const val G_TRAIN = "R 5.5 3 18.5 17 3.5;R 8 6 16 11 1.2;C 9.2 14.2 1;C 14.8 14.2 1;L 8.5 17 6.2 21;L 15.5 17 17.8 21"
    private const val G_CARD = "R 2.5 5.5 21.5 18.5 2.6;L 2.5 10 21.5 10;L 5.8 15 10.5 15"
    private const val G_WALLET = "R 3 6.5 21 19.5 2.6;Y 3 10.2 17 10.2 19 8.2;R 15 12.2 21 17 1.6;C 17.6 14.6 0.8"
    private const val G_BRIEFCASE = "R 3 8 21 19.5 2.6;Y 8.5 8 8.5 5 15.5 5 15.5 8;L 3 13.2 21 13.2;L 11 13.2 11 15.2;L 13 13.2 13 15.2"
    private const val G_LAPTOP = "R 5 5 19 15 1.6;Z 2.8 15.6 21.2 15.6 22 18.6 2 18.6"
    private const val G_GAMEPAD = "R 2.5 7.5 21.5 17.5 5;L 7.2 10.8 7.2 14.4;L 5.4 12.6 9 12.6;C 16 11.6 1.1;C 18.6 14 1.1"
    private const val G_STORE = "Z 4 3.8 20 3.8 21.5 9.5 2.5 9.5;Y 4.5 9.5 4.5 20.5 19.5 20.5 19.5 9.5;Y 9.5 20.5 9.5 14 14.5 14 14.5 20.5"
    private const val G_TOOTH = "Z 12 6.6 11.14 5.76 10.12 5.2 9.03 4.95 7.95 5.03 6.96 5.45 6.15 6.23 5.6 7.41 5.4 9 5.49 10.04 5.72 10.95 6.06 11.77 6.48 12.56 6.91 13.38 7.34 14.27 7.72 15.3 8 16.5 8.24 17.85 8.57 18.82 8.95 19.42 9.38 19.66 9.81 19.55 10.22 19.1 10.59 18.31 10.9 17.2 11.17 16.37 11.56 15.87 12 15.7 12.44 15.87 12.83 16.37 13.1 17.2 13.41 18.31 13.78 19.1 14.19 19.55 14.62 19.66 15.05 19.42 15.43 18.82 15.76 17.85 16 16.5 16.28 15.3 16.66 14.27 17.09 13.38 17.53 12.56 17.94 11.77 18.28 10.95 18.51 10.04 18.6 9 18.4 7.41 17.85 6.23 17.04 5.45 16.05 5.03 14.97 4.95 13.88 5.2 12.86 5.76 12 6.6"
    private const val G_MARTINI = "Z 3.5 4.5 20.5 4.5 12 13.6;L 12 13.6 12 20;L 7.5 20.5 16.5 20.5;L 7.4 8.2 16.6 8.2"
    private const val G_ICECREAM = "Z 6.2 10.4 6.4 8.9 6.98 7.5 7.9 6.3 9.1 5.38 10.5 4.8 12 4.6 13.5 4.8 14.9 5.38 16.1 6.3 17.02 7.5 17.6 8.9 17.8 10.4 17.8 10.4 16 12 14 10.8 12 12.2 10 10.8 8 12 6.2 10.4;Z 7.6 13.4 16.4 13.4 12 21.6;L 9.6 16.8 14.4 16.8"
    private const val G_WIFI = "Y 8.46 14.96 9.5 14.17 10.71 13.67 12 13.5 13.29 13.67 14.5 14.17 15.54 14.96;Y 5.28 11.78 6.72 10.6 8.36 9.72 10.15 9.18 12 9 13.85 9.18 15.64 9.72 17.28 10.6 18.72 11.78;Y 2.1 8.6 3.77 7.17 5.64 6.03 7.67 5.19 9.81 4.67 12 4.5 14.19 4.67 16.33 5.19 18.36 6.03 20.23 7.17 21.9 8.6;C 12 18.6 1.3"
    private const val G_COINS = "Z 19 6.4 18.31 7.61 16.36 8.59 13.56 9.13 10.44 9.13 7.64 8.59 5.69 7.61 5 6.4 5.69 5.19 7.64 4.21 10.44 3.67 13.56 3.67 16.36 4.21 18.31 5.19 19 6.4;L 5 6.4 5 17.6;L 19 6.4 19 17.6;Y 19 10.4 18.47 11.47 16.95 12.38 14.68 12.99 12 13.2 9.32 12.99 7.05 12.38 5.53 11.47 5 10.4;Y 19 14.4 18.47 15.47 16.95 16.38 14.68 16.99 12 17.2 9.32 16.99 7.05 16.38 5.53 15.47 5 14.4;Y 19 18.4 18.47 19.47 16.95 20.38 14.68 20.99 12 21.2 9.32 20.99 7.05 20.38 5.53 19.47 5 18.4"
    private const val G_BANK = "Z 2.5 9 12 3.5 21.5 9;L 3.5 20.5 20.5 20.5;L 6 11.5 6 18;L 10 11.5 10 18;L 14 11.5 14 18;L 18 11.5 18 18"
    private const val G_PIGGY = "Z 19.5 12.6 19.02 14.58 17.63 16.33 15.5 17.62 12.89 18.31 10.11 18.31 7.5 17.62 5.37 16.33 3.98 14.58 3.5 12.6 3.98 10.62 5.37 8.87 7.5 7.58 10.11 6.89 12.89 6.89 15.5 7.58 17.63 8.87 19.02 10.62 19.5 12.6;R 18.8 10.6 22 14.2 1.2;L 9.6 8.2 13.6 8.2;L 8 17.8 8 20.8;L 15 17.8 15 20.8;C 15.8 11 0.8;Y 7 8.4 7.6 5.4 10.4 7.2"
    private const val G_HOSPITAL = "R 4 4.5 20 20.5 2.6;L 12 8.2 12 16.8;L 7.6 12.5 16.4 12.5"
    private const val G_BULB = "Y 8.14 14.2 7.05 12.99 6.32 11.54 6.01 9.95 6.14 8.33 6.69 6.8 7.64 5.48 8.9 4.46 10.39 3.82 12 3.6 13.61 3.82 15.1 4.46 16.36 5.48 17.31 6.8 17.86 8.33 17.99 9.95 17.68 11.54 16.95 12.99 15.86 14.2 15.2 16.4 14.6 18.4 9.4 18.4 8.8 16.4 8.14 14.2;L 10 20.6 14 20.6"
    private const val G_KEY = "O 8 8 4.4;L 11.2 11.2 20.5 20.5;L 15.4 15.4 13.2 17.6;L 18.4 18.4 16.2 20.6"
    private const val G_PIZZA = "Z 12 21.2 3.4 6.8 20.6 6.8;Y 3.4 6.8 5.12 5.94 6.84 5.26 8.56 4.78 10.28 4.5 12 4.4 13.72 4.5 15.44 4.78 17.16 5.26 18.88 5.94 20.6 6.8;O 10 11.2 1.3;O 14.2 12.4 1.3;O 12 16.4 1.1"
    private const val G_TRASH = "L 4 6.5 20 6.5;Y 9 6.5 9 3.8 15 3.8 15 6.5;Z 6 6.5 7 20.5 17 20.5 18 6.5;L 10 10.5 10 17;L 14 10.5 14 17"
    private const val G_BEER = "Z 5 6.5 15.5 6.5 14.6 20.5 5.9 20.5;Y 15.2 9 19 9 19.8 10 19.8 14.2 19 15.2 14.9 15.2;Y 5 6.5 5.29 5.4 6.1 4.59 7.2 4.3 8.3 4.59 9.11 5.4 9.4 6.5;Y 8 5.6 8.32 4.4 9.2 3.52 10.4 3.2 11.6 3.52 12.48 4.4 12.8 5.6;Y 11.1 6.5 11.39 5.4 12.2 4.59 13.3 4.3 14.4 4.59 15.21 5.4 15.5 6.5"

    private fun specFor(icon: Int): String = when (icon) {
        R.drawable.ic_cat_cart -> G_CART
        R.drawable.ic_cat_food -> G_FOOD
        R.drawable.ic_cat_hygiene -> G_HYGIENE
        R.drawable.ic_cat_health -> G_HEALTH
        R.drawable.ic_cat_shirt -> G_SHIRT
        R.drawable.ic_cat_home -> G_HOME
        R.drawable.ic_cat_bus -> G_BUS
        R.drawable.ic_cat_zplane -> G_PLANE
        R.drawable.ic_cat_zbag -> G_BAG
        R.drawable.ic_cat_zcoffee -> G_COFFEE
        R.drawable.ic_cat_zdrink -> G_DRINK
        R.drawable.ic_cat_zstar -> G_STAR
        R.drawable.ic_cat_zcamera -> G_CAMERA
        R.drawable.ic_cat_zreceipt -> G_RECEIPT
        R.drawable.ic_cat_zwash -> G_WASH
        R.drawable.ic_cat_ztag -> G_TAG
        R.drawable.ic_cat_zticket -> G_TICKET
        R.drawable.ic_cat_zplate -> G_PLATE
        R.drawable.ic_cat_zexchange -> G_EXCHANGE
        R.drawable.ic_cat_pencil -> G_PENCIL
        R.drawable.ic_cat_plus -> G_PLUS
        R.drawable.ic_cat_zgrid -> G_GRID
        CAR -> G_CAR
        SCOOTER -> G_SCOOTER
        BOAT -> G_BOAT
        FUEL -> G_FUEL
        GIFT -> G_GIFT
        PHONE -> G_PHONE
        BED -> G_BED
        BEER -> G_BEER
        TRASH -> G_TRASH
        GYM -> G_GYM
        BOOK -> G_BOOK
        MUSIC -> G_MUSIC
        FILM -> G_FILM
        PILL -> G_PILL
        HEART -> G_HEART
        PAW -> G_PAW
        HAMMER -> G_HAMMER
        SCISSORS -> G_SCISSORS
        UMBRELLA -> G_UMBRELLA
        SUN -> G_SUN
        MOUNTAIN -> G_MOUNTAIN
        BIKE -> G_BIKE
        TRAIN -> G_TRAIN
        CARD -> G_CARD
        WALLET -> G_WALLET
        BRIEFCASE -> G_BRIEFCASE
        LAPTOP -> G_LAPTOP
        GAMEPAD -> G_GAMEPAD
        STORE -> G_STORE
        TOOTH -> G_TOOTH
        MARTINI -> G_MARTINI
        ICECREAM -> G_ICECREAM
        WIFI -> G_WIFI
        COINS -> G_COINS
        BANK -> G_BANK
        PIGGY -> G_PIGGY
        HOSPITAL -> G_HOSPITAL
        BULB -> G_BULB
        KEY -> G_KEY
        PIZZA -> G_PIZZA
        else -> G_TAG          // id desconhecido: etiqueta neutra (nunca falha)
    }

    private val cache = HashMap<Int, Glyph>()

    /** Desenha o ícone num quadrado [side] com canto (left, top). Os Paints vêm do
     * chamador (STROKE/FILL já configurados); aqui só se ajusta cor e espessura. */
    fun drawAt(canvas: Canvas, icon: Int, left: Float, top: Float, side: Float,
               color: Int, strokeUnits: Float, fill: Paint, stroke: Paint) {
        stroke.color = color; stroke.strokeWidth = strokeUnits
        stroke.strokeCap = Paint.Cap.ROUND; stroke.strokeJoin = Paint.Join.ROUND
        fill.color = color
        val sc = side / 24f
        canvas.save()
        canvas.translate(left, top)
        canvas.scale(sc, sc)
        get(icon).draw(canvas, fill, stroke)
        canvas.restore()
    }

    /** Ícone pronto a desenhar (Path em cache). Só na thread principal. */
    fun get(icon: Int): Glyph {
        val cached = cache[icon]
        if (cached != null) return cached
        val g = Glyph(specFor(icon))
        cache[icon] = g
        return g
    }

    /** Todas as especificações, para o teste que valida a sintaxe. */
    internal fun allSpecsForTest(): List<String> = listOf(
        G_CART, G_FOOD, G_HYGIENE, G_HEALTH, G_SHIRT, G_HOME, G_BUS, G_PLANE, G_BAG, G_COFFEE,
        G_DRINK, G_STAR, G_CAMERA, G_RECEIPT, G_WASH, G_TAG, G_TICKET, G_PLATE, G_EXCHANGE,
        G_PENCIL, G_PLUS, G_GRID, G_CAR, G_SCOOTER, G_BOAT, G_FUEL, G_GIFT, G_PHONE, G_BED, G_BEER, G_TRASH,
        G_GYM, G_BOOK, G_MUSIC, G_FILM, G_PILL, G_HEART, G_PAW, G_HAMMER, G_SCISSORS, G_UMBRELLA, G_SUN, G_MOUNTAIN, G_BIKE, G_TRAIN, G_CARD, G_WALLET, G_BRIEFCASE, G_LAPTOP, G_GAMEPAD, G_STORE, G_TOOTH, G_MARTINI, G_ICECREAM, G_WIFI,
        G_COINS, G_BANK, G_PIGGY, G_HOSPITAL, G_BULB, G_KEY, G_PIZZA)
}

internal class GlyphOp(val kind: Char, val v: FloatArray, val path: Path?)

/** Ícone interpretado: operações + Paths pré-construídos (espaço 24x24). */
internal class Glyph(spec: String) {
    private val ops = ArrayList<GlyphOp>()
    private val rect = RectF()

    init {
        for (raw in spec.split(";")) {
            val tok = raw.trim().split(" ").filter { it.isNotEmpty() }
            if (tok.isEmpty()) continue
            val kind = tok[0][0]
            val v = FloatArray(tok.size - 1) { i -> tok[i + 1].toFloat() }
            var path: Path? = null
            if (kind == 'Y' || kind == 'Z' || kind == 'G') {
                val p = Path()
                var i = 0
                while (i + 1 < v.size) {
                    if (i == 0) p.moveTo(v[0], v[1]) else p.lineTo(v[i], v[i + 1])
                    i += 2
                }
                if (kind != 'Y') p.close()
                path = p
            }
            ops.add(GlyphOp(kind, v, path))
        }
    }

    /** Desenha no espaço 24x24 (o chamador faz translate/scale). */
    fun draw(c: Canvas, fill: Paint, stroke: Paint) {
        for (op in ops) {
            val v = op.v
            when (op.kind) {
                'Y', 'Z' -> c.drawPath(op.path!!, stroke)
                'G' -> c.drawPath(op.path!!, fill)
                'C' -> c.drawCircle(v[0], v[1], v[2], fill)
                'O' -> c.drawCircle(v[0], v[1], v[2], stroke)
                'L' -> c.drawLine(v[0], v[1], v[2], v[3], stroke)
                'R' -> { rect.set(v[0], v[1], v[2], v[3]); c.drawRoundRect(rect, v[4], v[4], stroke) }
                'F' -> { rect.set(v[0], v[1], v[2], v[3]); c.drawRoundRect(rect, v[4], v[4], fill) }
                else -> {}
            }
        }
    }
}

/**
 * Vista de um ícone de categoria. Estende ImageView só para manter a compatibilidade
 * com o resto do código/testes (fundo, toque, descrição); NÃO usa imagens: desenha o
 * glifo em onDraw. O fundo (círculo da cor da categoria) é um GradientDrawable normal.
 */
internal class CatGlyphView(context: Context) : ImageView(context) {
    var icon: Int = 0
        set(value) { field = value; invalidate() }
    var glyphColor: Int = 0xFF1B1E24.toInt()
        set(value) { field = value; invalidate() }
    /** fração do lado da vista ocupada pelo glifo */
    var glyphScale: Float = 0.6f
        set(value) { field = value; invalidate() }
    /** pontinho no canto: «esta categoria tem subcategorias» */
    var badge: Boolean = false
        set(value) { field = value; invalidate() }
    /** espessura do traço em unidades da grelha 24 */
    var strokeUnits: Float = 2.0f
        set(value) { field = value; invalidate() }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = minOf(width, height) * glyphScale
        if (side <= 0f) return
        val s = side / 24f
        strokePaint.color = glyphColor
        strokePaint.strokeWidth = strokeUnits
        fillPaint.color = glyphColor
        canvas.save()
        canvas.translate((width - side) / 2f, (height - side) / 2f)
        canvas.scale(s, s)
        CatGlyphs.get(icon).draw(canvas, fillPaint, strokePaint)
        canvas.restore()
        if (badge) {
            val r = minOf(width, height) * 0.12f
            val cx = width - r * 1.5f
            val cy = r * 1.5f
            badgePaint.color = 0xFFFFFFFF.toInt(); badgePaint.style = Paint.Style.FILL
            canvas.drawCircle(cx, cy, r + 1.5f, badgePaint)
            badgePaint.color = 0xFF1B1E24.toInt()
            canvas.drawCircle(cx, cy, r * 0.62f, badgePaint)
        }
    }
}
