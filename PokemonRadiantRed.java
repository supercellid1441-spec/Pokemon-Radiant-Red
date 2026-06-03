import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class PokemonRadiantRed extends JPanel implements Runnable, KeyListener {

    private final int WIDTH = 800;
    private final int HEIGHT = 600;

    // Player variables (Starts safely near the bed upstairs)
    private int playerX = 120; 
    private int playerY = 320; 
    private final int playerSpeed = 4;
    private boolean leftPressed = false;
    private boolean rightPressed = false;
    private boolean upPressed = false;
    private boolean downPressed = false;

    // --- 12-PNG SPRITE CONFIGURATION ---
    private final int DIR_DOWN = 0;
    private final int DIR_UP = 1;
    private final int DIR_LEFT = 2;
    private final int DIR_RIGHT = 3;
    private int currentDirection = DIR_DOWN; 
    
    private final int[] WALK_CYCLE = {0, 1, 2, 1}; 
    private int cycleIndex = 1; 
    private int animTimer = 0;  
    private final int ANIM_SPEED_DELIMITER = 8; 

    private BufferedImage[][] playerSpriteMatrix = new BufferedImage[4][3];
    private boolean spritesLoaded = false;
    private final int SPRITE_WIDTH = 64;  
    private final int SPRITE_HEIGHT = 64; 

    // --- BACKGROUND ASSETS ---
    private BufferedImage bedroomBg;
    private BufferedImage livingRoomBg;
    private boolean backgroundsLoaded = false;

    // Game States
    private enum Location { BEDROOM, LIVING_ROOM, OUTSIDE }
    private Location currentLocation = Location.BEDROOM;
    
    // Story Events
    private boolean hasMetOak = false;
    private boolean isChoosingStarter = false;
    private String chosenPokemon = "None";

    // --- MODULAR COLLISION BOX SYSTEM ---
    private List<Rectangle> bedroomWalls = new ArrayList<>();
    private List<Rectangle> livingRoomWalls = new ArrayList<>();
    
    private Rectangle bedroomToLivingTrigger;
    private Rectangle livingToBedroomTrigger;
    private Rectangle livingToOutsideTrigger;

    // Visual helper to tune your boundaries perfectly in real-time
    private boolean debugMode = true; 

    public PokemonRadiantRed() {
        this.setPreferredSize(new Dimension(WIDTH, HEIGHT));
        this.setBackground(Color.BLACK);
        this.setFocusable(true);
        this.addKeyListener(this);

        initCollisionBoxes();
        loadGameAssets();

        Thread gameThread = new Thread(this);
        gameThread.start();
    }

    private void initCollisionBoxes() {

        // ============================================================
        // BEDROOM (UPSTAIRS) - 800x600
        // ============================================================

        // Outer boundary walls
        bedroomWalls.add(new Rectangle(0, 0, WIDTH, 40));            // Very top border
        bedroomWalls.add(new Rectangle(0, 0, 40, HEIGHT));           // Left border
        bedroomWalls.add(new Rectangle(WIDTH - 40, 0, 40, HEIGHT));  // Right border
        bedroomWalls.add(new Rectangle(0, HEIGHT - 40, WIDTH, 40));  // Bottom border

        // --- CENTER CONSOLE / TV SETUP ---
        // Keep the trainer from walking through the middle console on the rug.
        bedroomWalls.add(new Rectangle(360, 248, 86, 150));

        // --- STAIRCASE RAILING ---
        // These boxes hug the visible railing so the trainer cannot step on it.
        // The trigger stays just outside these walls so the stairs still feel natural.
        bedroomWalls.add(new Rectangle(526, 102, 10, 126));          // Left railing column
        bedroomWalls.add(new Rectangle(526, 102, 126, 8));           // Top cap of staircase area
        bedroomWalls.add(new Rectangle(526, 214, 126, 10));          // Bottom railing

        // BEDROOM TRIGGER: zone at the bottom of the staircase steps.
        // Walk down to this spot, face the stairs, then transition downstairs.
        bedroomToLivingTrigger = new Rectangle(598, 136, 54, 54);


        // ============================================================
        // LIVING ROOM (DOWNSTAIRS) - 800x600
        // ============================================================

        // Outer boundary walls
        livingRoomWalls.add(new Rectangle(0, 0, WIDTH, 40));
        livingRoomWalls.add(new Rectangle(0, 0, 40, HEIGHT));
        livingRoomWalls.add(new Rectangle(WIDTH - 40, 0, 40, HEIGHT));

        // Bottom wall split for front door gap
        livingRoomWalls.add(new Rectangle(0, HEIGHT - 40, 185, 40));
        livingRoomWalls.add(new Rectangle(335, HEIGHT - 40, WIDTH - 335, 40));

        // Downstairs gets its own boundary set instead of copying the upstairs layout.
        // This keeps the top floor and the lower floor feeling different.
        livingRoomWalls.add(new Rectangle(526, 102, 10, 126));        // Stair landing support
        livingRoomWalls.add(new Rectangle(526, 214, 126, 10));        // Lower railing
        livingRoomWalls.add(new Rectangle(40, 120, 452, 6));          // Upper hallway edge

        // LIVING ROOM TRIGGERS
        // Staircase up: same stair zone, but the downstairs map can use different blocks later.
        livingToBedroomTrigger = new Rectangle(598, 136, 54, 54);

        // Front door exit: player walks south through the gap
        livingToOutsideTrigger = new Rectangle(185, HEIGHT - 130, 150, 95);
    }
    
    private void loadGameAssets() {
        try {
            // 1. Load Player Sprite Grid
            int imageCounter = 1;
            for (int dir = 0; dir < 4; dir++) {
                for (int frame = 0; frame < 3; frame++) {
                    playerSpriteMatrix[dir][frame] = ImageIO.read(new File(imageCounter + ".png"));
                    imageCounter++;
                }
            }
            spritesLoaded = true;

            // 2. Load House Maps (Note: Fixed bedroom from .png to match your uploaded .jpg format)
            bedroomBg = ImageIO.read(new File("bedroom.png"));
            livingRoomBg = ImageIO.read(new File("livingroom.png"));
            backgroundsLoaded = true;

        } catch (IOException e) {
            System.out.println("NOTE: Running in fallback map drawing mode. Ensure image files match names.");
        }
    }

    @Override
    public void run() {
        while (true) {
            update();
            repaint(); 
            try {
                Thread.sleep(16); 
            } catch (InterruptedException e) {
                e.printStackTrace();
            }
        }
    }

    /**
     * Returns a bounding rectangle centered strictly at the player's feet
     */
    private Rectangle getPlayerFeetHitbox(int x, int y) {
        return new Rectangle(x + 16, y + 44, 32, 20);
    }

    private boolean canMove(int nextX, int nextY) {
        // Calculate where the player's feet would land next frame
        Rectangle prospectiveFeet = getPlayerFeetHitbox(nextX, nextY);

        if (currentLocation == Location.BEDROOM) {
            for (Rectangle wall : bedroomWalls) {
                if (prospectiveFeet.intersects(wall)) return false;
            }
        } 
        else if (currentLocation == Location.LIVING_ROOM) {
            for (Rectangle wall : livingRoomWalls) {
                if (prospectiveFeet.intersects(wall)) return false;
            }
        }
        
        return true;
    }

    private void update() {
        if (isChoosingStarter) return;

        boolean isMoving = false;
        int nextX = playerX;
        int nextY = playerY;

        // --- SINGLE AXIS MOVEMENT ---
        if (leftPressed) {
            currentDirection = DIR_LEFT;
            nextX -= playerSpeed;
            if (canMove(nextX, nextY)) {
                playerX = nextX;
                isMoving = true;
            }
        }
        else if (rightPressed) {
            currentDirection = DIR_RIGHT;
            nextX += playerSpeed;
            if (canMove(nextX, nextY)) {
                playerX = nextX;
                isMoving = true;
            }
        }
        else if (upPressed) {
            currentDirection = DIR_UP;
            nextY -= playerSpeed;
            if (canMove(nextX, nextY)) {
                playerY = nextY;
                isMoving = true;
            }
        }
        else if (downPressed) {
            currentDirection = DIR_DOWN;
            nextY += playerSpeed;
            if (canMove(nextX, nextY)) {
                playerY = nextY;
                isMoving = true;
            }
        }

        // --- ANIMATION TIMER SPEED ---
        if (isMoving) {
            animTimer++;
            if (animTimer >= ANIM_SPEED_DELIMITER) {
                animTimer = 0;
                cycleIndex = (cycleIndex + 1) % WALK_CYCLE.length; 
            }
        } else {
            cycleIndex = 1; // Return to perfect static idle facing current direction
            animTimer = 0; 
        }

        // --- EXPLICIT BOX INTERSECTS TELEPORTATION ENGINE ---
        Rectangle currentFeet = getPlayerFeetHitbox(playerX, playerY);
        
        // A. BEDROOM -> LIVING ROOM
        if (currentLocation == Location.BEDROOM) {
            if (bedroomToLivingTrigger != null && currentFeet.intersects(bedroomToLivingTrigger)) {
                currentLocation = Location.LIVING_ROOM;
                // Spawns safely south of the staircase landing facing forward
                playerX = 560;
                playerY = 220;
                currentDirection = DIR_DOWN;
            }
        }
        
        // B. LIVING ROOM INTERACTION ZONES
        else if (currentLocation == Location.LIVING_ROOM) {
            // Return upstairs via staircase
            if (livingToBedroomTrigger != null && currentFeet.intersects(livingToBedroomTrigger)) {
                currentLocation = Location.BEDROOM;
                // Spawns on the downstairs staircase landing so the player stops cleanly.
                playerX = 560;
                playerY = 180;
                currentDirection = DIR_DOWN;
            }
            
            // Exit House via Bottom Left Door Mat
            else if (livingToOutsideTrigger != null && currentFeet.intersects(livingToOutsideTrigger)) {
                currentLocation = Location.OUTSIDE;
                playerX = 120; 
                playerY = 320; 
                currentDirection = DIR_DOWN;
            }
        }

        // C. OUTSIDE EVENTS
        else if (currentLocation == Location.OUTSIDE && !hasMetOak && playerX > 300) {
            hasMetOak = true;
            isChoosingStarter = true; 
            currentDirection = DIR_RIGHT; 
            cycleIndex = 1; 
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2d = (Graphics2D) g;

        // 1. BACKGROUND RENDER
        if (backgroundsLoaded) {
            if (currentLocation == Location.BEDROOM) {
                g2d.drawImage(bedroomBg, 0, 0, WIDTH, HEIGHT, null);
            } else if (currentLocation == Location.LIVING_ROOM) {
                g2d.drawImage(livingRoomBg, 0, 0, WIDTH, HEIGHT, null);
            } else if (currentLocation == Location.OUTSIDE) {
                g2d.setColor(new Color(34, 139, 34)); 
                g2d.fillRect(0, 0, WIDTH, HEIGHT);
                g2d.setColor(Color.WHITE);
                g2d.setFont(new Font("Arial", Font.BOLD, 18));
                g2d.drawString("Pallet Town", 340, 100);
            }
        } else {
            g2d.setColor(Color.DARK_GRAY);
            g2d.fillRect(0, 0, WIDTH, HEIGHT);
            g2d.setColor(Color.WHITE);
            g2d.drawString("Map Fallback. Current Area: " + currentLocation, 50, 80);
        }

        // 2. RENDERING ACTIVE TRAINER
        if (spritesLoaded) {
            int frameToRender = WALK_CYCLE[cycleIndex];
            g2d.drawImage(playerSpriteMatrix[currentDirection][frameToRender], playerX, playerY, SPRITE_WIDTH, SPRITE_HEIGHT, null);
        } else {
            // Colored squares fallback
            if (currentDirection == DIR_DOWN) g2d.setColor(Color.RED);
            if (currentDirection == DIR_UP) g2d.setColor(Color.ORANGE);
            if (currentDirection == DIR_LEFT) g2d.setColor(Color.YELLOW);
            if (currentDirection == DIR_RIGHT) g2d.setColor(Color.MAGENTA);
            g2d.fillRect(playerX, playerY, SPRITE_WIDTH, SPRITE_HEIGHT);
        }

        // 3. COLLISION OVERLAY VISUALIZER (DEBUG MODE)
        if (debugMode) {
            // Draw Solid boundaries in transparent red
            g2d.setColor(new Color(255, 0, 0, 85));
            if (currentLocation == Location.BEDROOM) {
                for (Rectangle wall : bedroomWalls) g2d.fillRect(wall.x, wall.y, wall.width, wall.height);
                
                // Draw triggers in transparent green
                g2d.setColor(new Color(0, 255, 0, 110));
                g2d.fillRect(bedroomToLivingTrigger.x, bedroomToLivingTrigger.y, bedroomToLivingTrigger.width, bedroomToLivingTrigger.height);
            } 
            else if (currentLocation == Location.LIVING_ROOM) {
                for (Rectangle wall : livingRoomWalls) g2d.fillRect(wall.x, wall.y, wall.width, wall.height);
                
                g2d.setColor(new Color(0, 255, 0, 110));
                g2d.fillRect(livingToBedroomTrigger.x, livingToBedroomTrigger.y, livingToBedroomTrigger.width, livingToBedroomTrigger.height);
                g2d.fillRect(livingToOutsideTrigger.x, livingToOutsideTrigger.y, livingToOutsideTrigger.width, livingToOutsideTrigger.height);
            }

            // Draw player's active physical base in translucent Orange
            g2d.setColor(new Color(255, 140, 0, 180));
            Rectangle pFeet = getPlayerFeetHitbox(playerX, playerY);
            g2d.fillRect(pFeet.x, pFeet.y, pFeet.width, pFeet.height);

            // Instructions overlay
            g2d.setColor(Color.BLACK);
            g2d.fillRect(200, 5, 410, 25);
            g2d.setColor(Color.CYAN);
            g2d.setFont(new Font("Monospaced", Font.BOLD, 12));
            g2d.drawString("HITBOX ENGINE ACTIVE - PRESS 'H' TO TOGGLE VISUALS", 205, 22);
        }

        // 4. TELEMETRY DISPLAY
        g2d.setColor(Color.BLACK);
        g2d.fillRect(5, 5, 170, 45); 
        g2d.setColor(Color.GREEN);
        g2d.setFont(new Font("Monospaced", Font.BOLD, 14));
        g2d.drawString("PLAYER X: " + playerX, 12, 22);
        g2d.drawString("PLAYER Y: " + playerY, 12, 40);

        // 5. DIALOGUE INTERACTION OVERLAY
        if (currentLocation == Location.OUTSIDE && hasMetOak) {
            g2d.setColor(Color.BLUE);
            g2d.fillRect(500, 400, 50, 100); 
            g2d.setColor(Color.WHITE);
            g2d.setFont(new Font("Arial", Font.PLAIN, 14));
            g2d.drawString("Professor Oak: Hold it right there, Red!", 450, 360);

            if (isChoosingStarter) {
                g2d.drawString("Pick a starter! Press: 1 (Charmander) | 2 (Squirtle) | 3 (Bulbasaur)", 200, 230);
            } else {
                g2d.drawString("You chose " + chosenPokemon + "! Adventure awaits!", 280, 230);
            }
        }
    }

    @Override
    public void keyPressed(KeyEvent e) {
        int key = e.getKeyCode();
        if (key == KeyEvent.VK_LEFT) leftPressed = true;
        if (key == KeyEvent.VK_RIGHT) rightPressed = true;
        if (key == KeyEvent.VK_UP) upPressed = true;
        if (key == KeyEvent.VK_DOWN) downPressed = true;

        // Dynamic hotkey to toggle debug hitboxes on or off
        if (key == KeyEvent.VK_H) {
            debugMode = !debugMode;
        }

        if (isChoosingStarter) {
            if (key == KeyEvent.VK_1) { chosenPokemon = "Charmander"; isChoosingStarter = false; }
            if (key == KeyEvent.VK_2) { chosenPokemon = "Squirtle"; isChoosingStarter = false; }
            if (key == KeyEvent.VK_3) { chosenPokemon = "Bulbasaur"; isChoosingStarter = false; }
        }
    }

    @Override
    public void keyReleased(KeyEvent e) {
        int key = e.getKeyCode();
        if (key == KeyEvent.VK_LEFT) leftPressed = false;
        if (key == KeyEvent.VK_RIGHT) rightPressed = false;
        if (key == KeyEvent.VK_UP) upPressed = false;
        if (key == KeyEvent.VK_DOWN) downPressed = false;
    }

    @Override
    public void keyTyped(KeyEvent e) {}

    public static void main(String[] args) {
        JFrame frame = new JFrame("Pokemon Radiant Red");
        PokemonRadiantRed game = new PokemonRadiantRed();
        frame.add(game);
        frame.pack();
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }
}