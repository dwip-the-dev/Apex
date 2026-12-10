# 🐍 Snake

The classic Snake game, built from scratch with **plain HTML, CSS and JavaScript**: no frameworks, no libraries.

![Screenshot](screenshot.png)

## 🎮 Play

👉 **[Play it live](https://m4nuel-ceron.github.io/Game-Snake/)**

### Controls

- **Desktop:** arrow keys (`↑ ↓ ← →`) move the snake.
- **Mobile:** swipe on the board, or use the on-screen buttons.
- After a game over, press **"Play again"** to restart without reloading the page.

## ✨ Features

- 30×30 grid board with random food placement.
- Live score, plus a high score saved in `localStorage`.
- Game-over screen with the final score and a restart button.
- Full touch support: on-screen buttons and swipe gestures.

## 🛠️ Tech

- HTML5
- CSS3 (`grid`, `flexbox`, simple animations)
- JavaScript (vanilla, zero dependencies)

## 🚀 Run locally

No install needed. Open `index.html` in a browser, or serve the folder:

```bash
git clone https://github.com/M4NUEL-CERON/Game-Snake.git
cd Game-Snake
python3 -m http.server 8080
```

Then open [http://localhost:8080](http://localhost:8080).

## 📁 Project structure

```
Game-Snake/
├── index.html      # Page markup
├── css/
│   └── style.css   # Board, overlay and touch-control styles
├── js/
│   └── main.js     # Game loop, movement, collisions, score
└── screenshot.png  # Screenshot used in this README
```

## 🙋 Author

**Manuel Cerón** · [Portfolio](https://manuelceron.vercel.app) · [@M4NUEL-CERON](https://github.com/M4NUEL-CERON)

## 📄 License

[MIT](LICENSE)
