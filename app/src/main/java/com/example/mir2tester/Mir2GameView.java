package com.example.mir2tester;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.os.SystemClock;
import androidx.documentfile.provider.DocumentFile;
import java.io.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Native Canvas map viewport with local WIL textures, player sprite and continuous touch joystick. */
public final class Mir2GameView extends View {
    private final DocumentFile root;
    private final Runnable onExit;
    private final String characterName;
    private final int characterJob;
    private final int serverSpawnX;
    private final int serverSpawnY;
    private final int serverDirection;
    private final String serverMapName;
    private final int playerDress;
    private final int playerHair;
    private final int playerWeapon;
    private final int playerSex;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Mir2Movement movement = new Mir2Movement();
    private Mir2MapReader.MapData map;
    private Mir2WixWilReader tiles, smtiles, objects, hum, hair, weapon;
    private final LinkedHashMap<String, Bitmap> cache = new LinkedHashMap<>(128,0.75f,true);
    private long cachedBitmapBytes;
    private static final long MAX_BITMAP_CACHE_BYTES = 64L*1024L*1024L;
    private final Map<String, Mir2WixWilReader> libraries = new ConcurrentHashMap<>();
    private volatile List<DocumentFile> resourceFiles = Collections.emptyList();
    private final Set<String> pendingLibraryLoads = ConcurrentHashMap.newKeySet();
    private final Set<String> unavailableLibraries = ConcurrentHashMap.newKeySet();
    private String status = "正在读取本地传奇资源…";
    private float playerX, playerY, joyX, joyY, joyBaseX, joyBaseY;
    private boolean joystickHeld;
    private boolean runMode = true;
    private long lastFrame;
    private long sceneAnimationEpoch;
    private int facing = 4;
    private long movementActionStartedAt;
    private long lastMoveSendTick;
    private long lastServerSequence = -1L;
    private long lastActionResultSequence = -1L;
    private boolean playerMoving;
    private int playerAction; // 0=stand, 1=walk, 2=run
    private boolean playerActionAcked = true;
    private boolean actionLockPending;
    private boolean playerActionFinished;
    private int moveStartFacing;
    private float moveStartX, moveStartY, moveTargetX, moveTargetY;
    private long moveStartTick;
    private long moveDurationMs = 720L; // Delphi HA walk/run: 6 frames × 120ms
    private boolean hasAnimatedObjects;
    private float scale = 1f;
    private final Mir2Viewport viewport = new Mir2Viewport();
    private final Mir2Camera camera = new Mir2Camera();

    public Mir2GameView(Context context, DocumentFile root, Runnable onExit) {
        this(context, root, onExit, "", 0);
    }

    public Mir2GameView(Context context, DocumentFile root, Runnable onExit, String characterName, int characterJob) {
        this(context, root, onExit, characterName, characterJob, -1, -1, 4, null);
    }

    public Mir2GameView(Context context, DocumentFile root, Runnable onExit, String characterName,
                        int characterJob, int serverSpawnX, int serverSpawnY,
                        int serverDirection, String serverMapName) {
        this(context, root, onExit, characterName, characterJob, serverSpawnX, serverSpawnY,
            serverDirection, serverMapName, 0, 0, 0, 0);
    }

    public Mir2GameView(Context context, DocumentFile root, Runnable onExit, String characterName,
                        int characterJob, int serverSpawnX, int serverSpawnY,
                        int serverDirection, String serverMapName, int playerDress,
                        int playerHair, int playerWeapon, int playerSex) {
        super(context);
        this.root = root;
        this.onExit = onExit;
        this.characterName = characterName == null ? "" : characterName;
        this.characterJob = Math.max(0, Math.min(2, characterJob));
        this.serverSpawnX = serverSpawnX;
        this.serverSpawnY = serverSpawnY;
        this.serverDirection = Math.max(0, Math.min(7, serverDirection));
        this.serverMapName = serverMapName == null ? "" : serverMapName.trim();
        this.playerDress = Math.max(0, playerDress);
        this.playerHair = Math.max(0, playerHair);
        this.playerWeapon = Math.max(0, playerWeapon);
        this.playerSex = Math.max(0, Math.min(1, playerSex));
        this.facing = this.serverDirection;
        setLayerType(View.LAYER_TYPE_HARDWARE, null);
        setFocusable(true);
        Thread loader = new Thread(this::loadResources, "mir2-resource-loader");
        loader.setDaemon(true);
        loader.start();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        // Configure before the first draw as well: Android may deliver ACTION_DOWN
        // immediately after layout, before onDraw has initialized the viewport.
        viewport.configure(width, height, getResources().getDisplayMetrics().density);
    }

    private void loadResources() {
        try {
            List<DocumentFile> files = new ArrayList<>();
            collect(root, files, 0);
            resourceFiles = new ArrayList<>(files);
            if (serverMapName.isEmpty()) {
                throw new IOException("服务器未下发地图名称（缺少原版 SM_NEWMAP），拒绝猜测加载其他地图");
            }
            String requestedMap = serverMapName.toLowerCase(Locale.ROOT).endsWith(".map")
                ? serverMapName : serverMapName + ".map";
            DocumentFile mapFile = find(files, requestedMap);
            if (mapFile == null) {
                throw new IOException("找不到服务器指定地图：" + requestedMap + "；不再回退到 0.map 或任意地图");
            }
            Mir2MapReader.MapData loadedMap;
            try (InputStream in = getContext().getContentResolver().openInputStream(mapFile.getUri())) {
                if (in == null) throw new IOException("无法打开 " + mapFile.getName());
                loadedMap = Mir2MapReader.read(in, 64L*1024*1024);
            }
            // Delphi enters at the exact SM_LOGON Param/Tag coordinates.
            // Never substitute a guessed spawn or move the initial actor to a
            // nearby walkable tile: that would alter server-owned game state.
            if (serverSpawnX < 0 || serverSpawnY < 0) {
                throw new IOException("服务器未下发有效出生坐标（缺少原版 SM_LOGON Param/Tag）");
            }
            if (serverSpawnX >= loadedMap.width || serverSpawnY >= loadedMap.height) {
                throw new IOException("服务器出生坐标超出地图范围：" + serverSpawnX + "," + serverSpawnY
                    + " / " + loadedMap.width + "x" + loadedMap.height);
            }
            facing = serverDirection;
            playerX = serverSpawnX;
            playerY = serverSpawnY;
            tiles = openLibrary(files, "tiles");
            smtiles = openLibrary(files, "smtiles");
            objects = openLibrary(files, "objects");
            hum = openLibrary(files, "hum");
            hair = openLibrary(files, "hair");
            weapon = openLibrary(files, "weapon");
            // Delphi GetWHumImg/GetWWeaponImg switch to numbered appearance
            // libraries for high dress/weapon indices.
            int bodyFileIndex = (playerDress - playerSex) / 2;
            if (bodyFileIndex >= 50) openLibrary(files, "hum" + bodyFileIndex);
            int weaponFileIndex = (playerWeapon - playerSex) / 2;
            if (playerWeapon >= 2 && weaponFileIndex >= 100) openLibrary(files, "weapon" + weaponFileIndex);
            loadReferencedLibraries(files, loadedMap);
            // Scene animation is driven by Delphi's 50 ms scene tick even while
            // the player is standing still. Detect animated map cells once at load
            // time so the renderer can idle without a permanent redraw loop on static maps.
            hasAnimatedObjects = false;
            for (int y = 0; y < loadedMap.height && !hasAnimatedObjects; y++) {
                for (int x = 0; x < loadedMap.width; x++) {
                    Mir2MapReader.Tile tile = loadedMap.at(x, y);
                    if (tile != null && tile.animation > 0) {
                        hasAnimatedObjects = true;
                        break;
                    }
                }
            }
            status = "地图 " + loadedMap.width + "×" + loadedMap.height + " · MAP " + loadedMap.bytesPerTile + " bytes/tile"
                    + " · tiles " + (tiles!=null) + " · smtiles " + (smtiles!=null)
                    + " · objects " + (objects!=null) + " · hum " + (hum!=null) + " · hair " + (hair!=null) + " · weapon " + (weapon!=null);
            // Delphi m_nAniCount starts at zero when the scene is initialized.
            sceneAnimationEpoch=SystemClock.uptimeMillis();
            // Publish the completed scene only after map data and its libraries are ready.
            map = loadedMap;
        } catch (Exception e) {
            status = "资源加载失败：" + e.getMessage();
        }
        postInvalidate();
    }

    /** Load only the extra tile libraries actually referenced by this map. */
    private void loadReferencedLibraries(List<DocumentFile> files, Mir2MapReader.MapData data) {
        Set<String> required=new HashSet<>();
        for(int x=0;x<data.width;x++) for(int y=0;y<data.height;y++) {
            Mir2MapReader.Tile t=data.at(x,y);
            if(t.backFile>0) required.add("tiles"+t.backFile);
            if(t.middleFile>0) required.add("smtiles"+t.middleFile);
            int objectLibrary=t.area>=0?t.area:t.objectFile;
            if(objectLibrary>0) required.add("objects"+objectLibrary);
        }
        for(String key:required) {
            if(!libraries.containsKey(key)) openLibrary(files,key);
        }
    }

    private static void collect(DocumentFile dir, List<DocumentFile> out, int depth) {
        if (dir==null || depth>6 || !dir.isDirectory()) return;
        for (DocumentFile f : dir.listFiles()) {
            if (f.isDirectory()) collect(f,out,depth+1);
            else out.add(f);
        }
    }
    private static DocumentFile find(List<DocumentFile> files, String name) {
        for (DocumentFile f:files) if (name.equalsIgnoreCase(f.getName())) return f;
        return null;
    }
    private void ensureExtraLibrary(String key) {
        if (libraries.containsKey(key) || unavailableLibraries.contains(key)) return;
        List<DocumentFile> files = resourceFiles;
        if (files.isEmpty() || !pendingLibraryLoads.add(key)) return;
        Thread loader = new Thread(() -> {
            try {
                if (openLibrary(files, key) == null) unavailableLibraries.add(key);
            } finally {
                pendingLibraryLoads.remove(key);
                postInvalidate();
            }
        }, "mir2-extra-library-" + key);
        loader.setDaemon(true);
        loader.start();
    }

    private Mir2WixWilReader openLibrary(List<DocumentFile> files, String key) {
        // The 10th-anniversary client may ship WZL/WZX; prefer that native pair.
        DocumentFile wzx=find(files,key+".wzx"), wzl=find(files,key+".wzl");
        DocumentFile wix=find(files,key+".wix"), wil=find(files,key+".wil");
        try {
            if (wzx!=null && wzl!=null) {
                byte[] ix=readAll(wzx,32*1024*1024);
                File dataPath=stageImageLibraryInCache(wzl,key,".wzl");
                Mir2WixWilReader lib=Mir2WixWilReader.openWzlWzx(ix,dataPath,Mir2Palette.rgba());
                libraries.put(key,lib);
                return lib;
            }
            if (wix==null || wil==null) return null;
            byte[] ix=readAll(wix,32*1024*1024);
            // WIL is memory-mapped from app-private cache; SAF content:// paths
            // are not filesystem paths and must be staged before mapping.
            File dataPath=stageImageLibraryInCache(wil,key,".wil");
            Mir2WixWilReader lib=Mir2WixWilReader.open(ix,dataPath,Mir2Palette.rgba());
            libraries.put(key,lib);
            return lib;
        } catch(Exception e) { status=key+" 素材库读取失败："+e.getMessage(); return null; }
    }
    private File stageImageLibraryInCache(DocumentFile source,String key,String extension) throws IOException {
        File dir=new File(getContext().getCacheDir(),"mir2-image-libraries");
        if(!dir.isDirectory() && !dir.mkdirs()) throw new IOException("无法创建图片资源缓存目录");
        long length=source.length();
        long modified=source.lastModified();
        String safeKey=key.replaceAll("[^A-Za-z0-9_-]","_");
        String safeExt=extension.startsWith(".")?extension:"."+extension;
        File target=new File(dir,safeKey+"-"+length+"-"+modified+safeExt);
        if(target.isFile() && (length<0 || target.length()==length)) return target;
        File temp=new File(dir,target.getName()+".part");
        try(InputStream in=getContext().getContentResolver().openInputStream(source.getUri());
            OutputStream out=new BufferedOutputStream(new FileOutputStream(temp))) {
            if(in==null) throw new IOException("无法打开 "+source.getName());
            byte[] buffer=new byte[1024*1024];
            long copied=0;
            int count;
            while((count=in.read(buffer))!=-1) {
                copied+=count;
                if(copied>Integer.MAX_VALUE) throw new IOException("图片资源超过 2GB 地址空间限制");
                out.write(buffer,0,count);
            }
            out.flush();
            if(length>=0 && copied!=length) throw new IOException("图片资源复制不完整："+copied+"/"+length);
        } catch(IOException e) {
            temp.delete();
            throw e;
        }
        if(target.exists() && !target.delete()) { temp.delete(); throw new IOException("无法替换图片资源缓存"); }
        if(!temp.renameTo(target)) { temp.delete(); throw new IOException("无法完成图片资源缓存写入"); }
        return target;
    }

    private byte[] readAll(DocumentFile f,long limit) throws IOException {
        try(InputStream in=getContext().getContentResolver().openInputStream(f.getUri()); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            if(in==null)throw new IOException("无法打开 "+f.getName());
            byte[] buf=new byte[65536]; int n;
            while((n=in.read(buf))!=-1){if((long)out.size()+n>limit)throw new IOException(f.getName()+" 超过读取上限");out.write(buf,0,n);}
            return out.toByteArray();
        }
    }
    private Bitmap texture(Mir2WixWilReader lib,String key,int index) {
        if(lib==null || index<0) return null;
        String cacheKey=key+":"+index;
        if(cache.containsKey(cacheKey)) return cache.get(cacheKey);
        try {
            Bitmap b=lib.decode(index);
            cache.put(cacheKey,b);
            if(b!=null) cachedBitmapBytes+=b.getByteCount();
            trimTextureCache(cacheKey);
            return b;
        } catch(Exception ignored) {
            cache.put(cacheKey,null);
            trimTextureCache(cacheKey);
            return null;
        }
    }

    /** Keep decoded textures bounded; WIL bytes themselves are memory-mapped. */
    private void trimTextureCache(String protectedKey) {
        if(cachedBitmapBytes<=MAX_BITMAP_CACHE_BYTES)return;
        Iterator<Map.Entry<String,Bitmap>> it=cache.entrySet().iterator();
        while(cachedBitmapBytes>MAX_BITMAP_CACHE_BYTES && it.hasNext()) {
            Map.Entry<String,Bitmap> entry=it.next();
            if(entry.getKey().equals(protectedKey))continue;
            Bitmap old=entry.getValue();
            if(old!=null) {
                cachedBitmapBytes-=old.getByteCount();
                if(!old.isRecycled())old.recycle();
            }
            it.remove();
        }
    }
    private Mir2WixWilReader library(Mir2WixWilReader base, String key, int fileIndex) {
        String suffix=fileIndex==0?"":String.valueOf(fileIndex);
        return suffix.isEmpty()?base:libraries.get(key+suffix);
    }

    private void drawLayer(Canvas c, Mir2WixWilReader lib, String key, int gx, int gy, int index, int fileIndex, float left, float top, boolean bottomAlign) {
        if(index<0)return;
        String suffix=fileIndex==0?"":String.valueOf(fileIndex);
        Mir2WixWilReader target=library(lib,key,fileIndex);
        Bitmap b=texture(target,key+suffix,index);
        if(b==null)return;
        float y=bottomAlign?Mir2FramePlacement.bottomAlignedTileY(top,32f,b.getHeight(),scale):top;
        c.drawBitmap(b,null,new RectF(left,y,left+b.getWidth()*scale,y+b.getHeight()*scale),paint);
    }

    /** Object-layer animation and additive blend placement mirror frontend/map/MapActor.mjs. */
    /** Front-object drawing follows Delphi's two passes and WIL frame placement rules. */
    private void drawObjectLayer(Canvas c, Mir2MapReader.Tile tile, int gx, int gy,
                                 float left, float top, long now, boolean cellTilePass) {
        if(tile.object<0)return;
        // Delphi's classic 12-byte TMapInfo selects the object WIL via btArea.
        // The extended JS layout stores the selector in objectFile instead.
        int objectLibrary=tile.area>=0?tile.area:tile.objectFile;
        Mir2WixWilReader target=library(objects,"objects",objectLibrary);
        String suffix=objectLibrary==0?"":String.valueOf(objectLibrary);
        int image=tile.object;
        if(tile.animation>0) {
            long aniTick=Math.max(0L,now-sceneAnimationEpoch)/50L; // Delphi m_nAniCount starts at scene load and advances every 50 ms.
            int cycle=tile.animation*(1+tile.animationTick);
            image+=(int)((aniTick%cycle)/(1+tile.animationTick));
        }
        if((tile.doorOffset&0x80)!=0 && (tile.doorIndex&0x7f)>0)
            image+=(tile.doorOffset&0x7f);

        Bitmap bitmap=texture(target,"objects"+suffix,image);
        if(bitmap==null)return;
        boolean cellSized=bitmap.getWidth()==48 && bitmap.getHeight()==32;
        // Delphi's first front pass paints every 48x32 frame, including blend
        // frames. Its second pass paints tall non-blend objects and then the
        // special GetObjsEx blend pass, so blend tiles may be drawn twice.
        if(cellTilePass && !cellSized)return;
        if(!cellTilePass && !tile.blend && cellSized)return;

        float x=left, y=Mir2FramePlacement.bottomAlignedTileY(top,32f,bitmap.getHeight(),scale);
        if(tile.blend && !cellTilePass) {
            try {
                Mir2WixWilReader.Image info=target.imageInfo(image);
                if(info!=null){
                    x=Mir2FramePlacement.blendTileX(left,info.px,scale);
                    y=Mir2FramePlacement.blendTileY(top,info.py,scale);
                }
            } catch(Exception ignored) {}
            paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
            c.drawBitmap(bitmap,null,new RectF(x,y,x+bitmap.getWidth()*scale,y+bitmap.getHeight()*scale),paint);
            paint.setXfermode(null);
        } else {
            c.drawBitmap(bitmap,null,new RectF(x,y,x+bitmap.getWidth()*scale,y+bitmap.getHeight()*scale),paint);
        }
    }

    private float getScaleSafe() { return Math.max(0.25f, scale); }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        long now=SystemClock.uptimeMillis();
        if(lastFrame==0)lastFrame=now;
        lastFrame=now;

        // SM_TURN and SM_MOVEFAIL are authoritative corrections. Normal self
        // SM_WALK/SM_RUN echoes are intentionally ignored, as in Delphi ClMain.
        long serverSequence = Mir2GameSession.updateSequence;
        if (serverSequence != lastServerSequence) {
            if (Mir2GameSession.playerX >= 0 && Mir2GameSession.playerY >= 0) {
                playerX = Mir2GameSession.playerX;
                playerY = Mir2GameSession.playerY;
                facing = Mir2GameSession.direction;
                playerMoving = false;
                playerAction = 0;
                movementActionStartedAt = now;
            }
            playerActionAcked = true;
            actionLockPending = false;
            playerActionFinished = false;
            lastServerSequence = serverSequence;
        }

        // Delphi SendActMsg locks the next action until the server returns +GOOD/+FAIL.
        long actionSequence = Mir2GameSession.actionResultSequence;
        if (actionSequence != lastActionResultSequence) {
            lastActionResultSequence = actionSequence;
            if (actionLockPending) {
                actionLockPending = false;
                if (Mir2GameSession.lastActionAccepted) {
                    playerActionAcked = true;
                    if (playerActionFinished) {
                        playerAction = 0;
                        playerActionFinished = false;
                        movementActionStartedAt = now;
                    }
                } else {
                    playerX = moveStartX;
                    playerY = moveStartY;
                    facing = moveStartFacing;
                    Mir2GameSession.restorePredictedPlayer(Math.round(moveStartX), Math.round(moveStartY), moveStartFacing);
                    playerMoving = false;
                    playerAction = 0;
                    playerActionAcked = true;
                    playerActionFinished = false;
                    movementActionStartedAt = now;
                }
            }
        }
        if (actionLockPending && now - lastMoveSendTick > 10_000L) {
            // Delphi ServerAcceptNextAction has the same 10-second safety unlock.
            actionLockPending = false;
            playerActionAcked = true;
            if (playerActionFinished) {
                playerAction = 0;
                playerActionFinished = false;
                movementActionStartedAt = now;
            }
        }

        // TActor.Run moves the local actor immediately to the command target and
        // animates the shift over the six-frame Delphi walk/run action.
        if (playerMoving) {
            float progress = Math.min(1f, Math.max(0f,
                (now - moveStartTick) / (float) moveDurationMs));
            playerX = moveStartX + (moveTargetX - moveStartX) * progress;
            playerY = moveStartY + (moveTargetY - moveStartY) * progress;
            if (progress >= 1f) {
                playerX = moveTargetX;
                playerY = moveTargetY;
                playerMoving = false;
                playerActionFinished = true;
                if (playerActionAcked) {
                    playerAction = 0;
                    playerActionFinished = false;
                    movementActionStartedAt = now;
                }
            }
        }

        if (map != null && movement.isActive() && !playerMoving && playerAction == 0 && !actionLockPending &&
            now - lastMoveSendTick >= 50L) {
            int direction = movement.direction();
            int dx = movement.tileDeltaX();
            int dy = movement.tileDeltaY();
            int cellX = Math.round(playerX);
            int cellY = Math.round(playerY);
            if (dx != 0 || dy != 0) {
                int firstX = cellX + dx;
                int firstY = cellY + dy;
                Mir2MapReader.Tile first = map.at(firstX, firstY);
                boolean firstCanMove = first != null && first.canStand &&
                    !Mir2WorldState.isOccupied(firstX, firstY);
                boolean moved = false;
                if (runMode) {
                    // Delphi CanRun checks both the intermediate and two-cell target;
                    // a blocked run does not silently degrade into a walk.
                    int targetX = cellX + dx * 2;
                    int targetY = cellY + dy * 2;
                    Mir2MapReader.Tile second = map.at(targetX, targetY);
                    if (firstCanMove && second != null && second.canStand &&
                        !Mir2WorldState.isOccupied(targetX, targetY)) {
                        if (Mir2GameSession.sendMove(true, targetX, targetY, direction)) {
                            beginLocalMove(targetX, targetY, direction, true, now);
                            moved = true;
                        }
                    }
                } else if (firstCanMove) {
                    int targetX = cellX + dx;
                    int targetY = cellY + dy;
                    if (Mir2GameSession.sendMove(false, targetX, targetY, direction)) {
                        beginLocalMove(targetX, targetY, direction, false, now);
                        moved = true;
                    }
                }
                if (!moved && direction != facing &&
                    Mir2GameSession.sendTurn(cellX, cellY, direction)) {
                    moveStartX = playerX;
                    moveStartY = playerY;
                    moveStartFacing = facing;
                    facing = direction;
                    playerAction = 0;
                    playerActionAcked = false;
                    actionLockPending = true;
                    playerActionFinished = false;
                    movementActionStartedAt = now;
                    lastMoveSendTick = now;
                }
            }
        }
        if (movement.isActive() || playerMoving || playerAction != 0 || actionLockPending) postInvalidateOnAnimation();
        canvas.drawColor(Color.rgb(25,32,24));
        viewport.configure(getWidth(), getHeight(), getResources().getDisplayMetrics().density);
        viewport.begin(canvas);
        scale = 1f;
        float cx=Mir2Viewport.LOGICAL_WIDTH/2f, cy=Mir2Viewport.LOGICAL_HEIGHT*0.43f;
        camera.setLogicalCenter(cx, cy);
        // Actor DrawChr is anchored one map row above its logical standing tile.
        camera.setWorldPosition(playerX, playerY - 1f);
        if(map!=null) {
            // Four explicit scene passes: Ground -> Decor -> Object/Actor -> UI.
            // The camera is applied only to map-space passes; overlay controls below
            // remain in the fixed 640x480 logical canvas.
            Mir2VisibleBounds.Bounds visible=Mir2VisibleBounds.calculate(
                    camera, map.width, map.height, 2, 2, 8);
            int left=visible.left, right=visible.right;
            int top=visible.top, bottom=visible.bottom;
            drawGroundPass(canvas,left,right,top,bottom);
            drawDecorPass(canvas,left,right,top,bottom);
            // Delphi draws 48x32 front tiles before row-sorted tall objects.
            drawBaseObjectPass(canvas,left,right,top,bottom,now);
            drawObjectActorPass(canvas,left,right,top,bottom,now);
        }
        drawUiOverlay(canvas);
        viewport.end(canvas);
        // Tile/object frame indices are calculated from elapsed 50 ms Delphi ticks.
        // Keep animated scenes repainting while idle; static scenes remain idle.
        if (hasAnimatedObjects && !movement.isActive()) postInvalidateDelayed(50L);
    }


    private void beginLocalMove(int targetX, int targetY, int direction, boolean run, long now) {
        moveStartX = playerX;
        moveStartY = playerY;
        moveStartFacing = facing;
        moveTargetX = targetX;
        moveTargetY = targetY;
        moveStartTick = now;
        moveDurationMs = run ? 720L : 540L; // Delphi HA: run 6×120ms, walk 6×90ms.
        playerMoving = true;
        playerAction = run ? 2 : 1;
        playerActionAcked = false;
        actionLockPending = true;
        playerActionFinished = false;
        movementActionStartedAt = now;
        facing = direction;
        lastMoveSendTick = now;
    }

    /** Screen-space UI overlay. It is intentionally outside Camera transforms. */
    private void drawUiOverlay(Canvas canvas) {
        drawJoystick(canvas);
        drawRunToggle(canvas);
        paint.setColor(Color.WHITE);paint.setTextSize(14f);paint.setStyle(Paint.Style.FILL);
        canvas.drawText(status,16,Mir2Viewport.LOGICAL_HEIGHT-16f,paint);
        if(!characterName.isEmpty()) {
            paint.setColor(0xFFFFE2A3);
            paint.setTextSize(16f);
            String[] jobs={"战士","法师","道士"};
            canvas.drawText(characterName+"  ·  "+jobs[characterJob],16,30f,paint);
        }
        paint.setColor(0xFFE8D2A0);paint.setTextSize(16f);
        canvas.drawText("返回",Mir2Viewport.LOGICAL_WIDTH-72f,42f,paint);
    }

    /** Delphi DrawTileMap places 2x2 ground images only at even map coordinates. */
    private void drawGroundPass(Canvas canvas,int left,int right,int top,int bottom) {
        for(int y=top;y<=bottom;y++) for(int x=left;x<=right;x++) {
            if((x&1)!=0 || (y&1)!=0) continue;
            Mir2MapReader.Tile tile=map.at(x,y);
            PointF p=camera.worldToLogical(x,y);
            drawLayer(canvas,tiles,"tiles",x,y,tile.back,tile.backFile,p.x,p.y,false);
        }
    }

    /** Delphi DrawTileMap paints the complete middle layer before front objects and actors. */
    private void drawDecorPass(Canvas canvas,int left,int right,int top,int bottom) {
        for(int y=top;y<=bottom;y++) for(int x=left;x<=right;x++) {
            Mir2MapReader.Tile tile=map.at(x,y);
            PointF p=camera.worldToLogical(x,y);
            drawLayer(canvas,smtiles,"smtiles",x,y,tile.middle,tile.middleFile,p.x,p.y,false);
        }
    }

    /** First front-object pass: ordinary 48x32 tiles precede tall objects. */
    private void drawBaseObjectPass(Canvas canvas,int left,int right,int top,int bottom,long now) {
        for(int y=top;y<=bottom;y++) for(int x=left;x<=right;x++) {
            Mir2MapReader.Tile tile=map.at(x,y);
            PointF p=camera.worldToLogical(x,y);
            drawObjectLayer(canvas,tile,x,y,p.x,p.y,now,true);
        }
    }

    private static final class ActorDrawItem {
        final Mir2WorldActor actor;
        final boolean player;
        final float x, y;
        ActorDrawItem(Mir2WorldActor actor, boolean player, float x, float y) {
            this.actor = actor; this.player = player; this.x = x; this.y = y;
        }
    }

    /** Delphi row painter: all actors are sorted by map Y and interleaved with tall objects. */
    private void drawObjectActorPass(Canvas canvas,int left,int right,int top,int bottom,long now) {
        List<ActorDrawItem> actors = new ArrayList<>();
        actors.add(new ActorDrawItem(null, true, playerX, playerY));
        for (Mir2WorldActor actor : Mir2WorldState.snapshot()) {
            prepareWorldActorMovement(actor);
            float ax = actor.renderX(now);
            float ay = actor.renderY(now);
            if (ax < left - 2 || ax > right + 2 || ay < top - 2 || ay > bottom + 2) continue;
            actors.add(new ActorDrawItem(actor, false, ax, ay));
        }
        actors.sort((a, b) -> {
            int byY = Float.compare(a.y, b.y);
            return byY != 0 ? byY : Float.compare(a.x, b.x);
        });

        int actorIndex = 0;
        for (int y = top; y <= bottom; y++) {
            while (actorIndex < actors.size() &&
                Mir2SceneDepth.actorBeforeObject(actors.get(actorIndex).y, y)) {
                drawActorItem(canvas, actors.get(actorIndex++), now);
            }
            for (int x = left; x <= right; x++) {
                Mir2MapReader.Tile tile = map.at(x, y);
                PointF p = camera.worldToLogical(x, y);
                drawObjectLayer(canvas, tile, x, y, p.x, p.y, now, false);
            }
            while (actorIndex < actors.size() && actors.get(actorIndex).y <= y) {
                drawActorItem(canvas, actors.get(actorIndex++), now);
            }
        }
        while (actorIndex < actors.size()) drawActorItem(canvas, actors.get(actorIndex++), now);
    }

    private void prepareWorldActorMovement(Mir2WorldActor actor) {
        if (actor.action != Mir2OriginalProtocol.SM_WALK &&
            actor.action != Mir2OriginalProtocol.SM_RUN &&
            actor.action != Mir2OriginalProtocol.SM_BACKSTEP) return;
        if (actor.race() == 0) {
            actor.setMoveDurationMs(actor.action == Mir2OriginalProtocol.SM_RUN ? 720L : 540L);
            return;
        }
        Mir2MonsterActions.MonsterAction actions =
            Mir2MonsterActions.forRace(actor.race(), actor.appearance());
        if (actions != null && actions.walk != null && actions.walk.frame > 0) {
            actor.setMoveDurationMs(Math.max(1, actions.walk.frame * actions.walk.frameTime));
        }
    }

    private void drawActorItem(Canvas canvas, ActorDrawItem item, long now) {
        if (item.player) drawPlayer(canvas, now);
        else if (item.actor != null) drawWorldActor(canvas, item.actor, now);
    }

    private void drawWorldActor(Canvas c, Mir2WorldActor actor, long now) {
        if (actor.race() == 0) {
            drawHumanWorldActor(c, actor, now);
        } else if (actor.race() == 50) {
            drawNpcWorldActor(c, actor, now);
        } else {
            drawMonsterWorldActor(c, actor, now);
        }
    }

    /** Human actor draw follows THumActor's body/hair/weapon and WORDER passes. */
    private void drawHumanWorldActor(Canvas c, Mir2WorldActor actor, long now) {
        int sex = actor.sex();
        int dress = actor.dress();
        int weaponNumber = actor.weapon();
        int hairNumber = actor.hair();
        int bodyFileIndex = actor.bodyFileIndex();
        String bodyKey = bodyFileIndex >= 50 ? "hum" + bodyFileIndex : "hum";
        if (bodyFileIndex >= 50) ensureExtraLibrary(bodyKey);
        Mir2WixWilReader bodyLibrary = bodyFileIndex >= 50 ? libraries.get(bodyKey) : hum;
        int bodyIndex = bodyFileIndex >= 50 ? 600 * sex : 600 * dress;

        int weaponFileIndex = actor.weaponFileIndex();
        String weaponKey = weaponFileIndex >= 100 ? "weapon" + weaponFileIndex : "weapon";
        if (weaponFileIndex >= 100) ensureExtraLibrary(weaponKey);
        Mir2WixWilReader weaponLibrary = weaponFileIndex >= 100 ? libraries.get(weaponKey) : weapon;

        int hairIndex = -1;
        if (hair != null && hair.imageCount() > 0) {
            int hairCount = hair.imageCount() / 600 / 2;
            int hairStyle = Math.min(hairNumber, Math.max(0, hairCount - 1));
            hairStyle *= 2;
            if (hairStyle > 1) hairIndex = 600 * (hairStyle + sex);
        }

        int actionCode = actor.animationAction(now);
        Mir2ActorAnimation.Action action;
        switch (actionCode) {
            case Mir2OriginalProtocol.SM_RUN: action = Mir2ActorAnimation.Action.RUN; break;
            case Mir2OriginalProtocol.SM_WALK:
            case Mir2OriginalProtocol.SM_BACKSTEP: action = Mir2ActorAnimation.Action.WALK; break;
            case Mir2OriginalProtocol.SM_THROW:
            case Mir2OriginalProtocol.SM_HIT: action = Mir2ActorAnimation.Action.ATTACK; break;
            case Mir2OriginalProtocol.SM_FIRE_HIT: action = Mir2ActorAnimation.Action.FIRE_HIT_READY; break;
            case Mir2OriginalProtocol.SM_SIT_DOWN: action = Mir2ActorAnimation.Action.SITDOWN; break;
            case Mir2OriginalProtocol.SM_HEAVY_HIT: action = Mir2ActorAnimation.Action.HEAVY_HIT; break;
            case Mir2OriginalProtocol.SM_BIG_HIT: action = Mir2ActorAnimation.Action.BIG_HIT; break;
            case Mir2OriginalProtocol.SM_SPELL: action = Mir2ActorAnimation.Action.SPELL; break;
            case Mir2OriginalProtocol.SM_STRUCK: action = Mir2ActorAnimation.Action.STRUCK; break;
            case Mir2OriginalProtocol.SM_DEATH:
            case Mir2OriginalProtocol.SM_SKELETON:
            case Mir2OriginalProtocol.SM_NOW_DEATH: action = Mir2ActorAnimation.Action.DIE; break;
            default: action = Mir2ActorAnimation.Action.STAND; break;
        }
        boolean oneShot = actionCode == Mir2OriginalProtocol.SM_THROW ||
            actionCode == Mir2OriginalProtocol.SM_FIRE_HIT ||
            actionCode == Mir2OriginalProtocol.SM_SIT_DOWN ||
            actionCode == Mir2OriginalProtocol.SM_HIT ||
            actionCode == Mir2OriginalProtocol.SM_HEAVY_HIT ||
            actionCode == Mir2OriginalProtocol.SM_BIG_HIT ||
            actionCode == Mir2OriginalProtocol.SM_SPELL ||
            actionCode == Mir2OriginalProtocol.SM_STRUCK;
        long actionStart = actor.animationStartTime(now);
        if (oneShot && now - actionStart >= action.getFrames() * action.getFrameTimeMs()) {
            actor.setAction(Mir2OriginalProtocol.SM_TURN, actor.direction, now);
            action = Mir2ActorAnimation.Action.STAND;
            actionStart = now;
        }
        int frame = Mir2ActorAnimation.INSTANCE.frameIndex(now, action, actor.direction,
                actionStart, 0L);
        if (frame < 0 || frame >= 600) return;

        float renderX = actor.renderX(now);
        float renderY = actor.renderY(now);
        PointF base = camera.worldToLogical(renderX, renderY - 1f);
        float x = base.x, y = base.y;

        int finalBodyIndex = bodyIndex + frame;
        int finalWeaponIndex = weaponFileIndex >= 100 ? 600 * sex + frame : 600 * weaponNumber + frame;
        boolean hasWeapon = weaponNumber >= 2 && weaponLibrary != null;
        boolean weaponBehind = Mir2WeaponLayerOrder.isBehind(sex, frame);
        if (hasWeapon && weaponBehind) drawActorLayer(c, weaponLibrary, weaponKey, finalWeaponIndex, x, y);

        Bitmap body = bodyLibrary == null ? null : texture(bodyLibrary, bodyKey, finalBodyIndex);
        Mir2WixWilReader bodyInfoLibrary = bodyLibrary;
        int bodyInfoIndex = finalBodyIndex;
        if (body == null && hum != null) {
            body = texture(hum, "hum", 600 * sex + frame);
            bodyInfoLibrary = hum;
            bodyInfoIndex = 600 * sex + frame;
        }
        if (body != null && bodyInfoLibrary != null) drawActorBitmap(c, body, bodyInfoLibrary, bodyInfoIndex, x, y);
        if (hairIndex >= 0 && hair != null) drawActorLayer(c, hair, "hair", hairIndex + frame, x, y);
        if (hasWeapon && !weaponBehind) drawActorLayer(c, weaponLibrary, weaponKey, finalWeaponIndex, x, y);

        if (!actor.name.isEmpty()) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            paint.setTextSize(12f * scale);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setShadowLayer(2f * scale, scale, scale, Color.BLACK);
            c.drawText(actor.name, x + (body == null ? 24f : body.getWidth() * scale / 2f), y - 4f * scale, paint);
            paint.clearShadowLayer();
            paint.setTextAlign(Paint.Align.LEFT);
        }
    }

    private void drawNpcWorldActor(Canvas c, Mir2WorldActor actor, long now) {
        int appearance = actor.appearance();
        Mir2MonsterActions.MonsterAction actions = Mir2MonsterActions.forRace(50, appearance);
        int actionCode = actor.animationAction(now);
        Mir2MonsterActions.ActionInfo actionInfo = monsterActionInfo(actions, actionCode);
        if (actionInfo == null || actionInfo.frame <= 0) return;
        boolean loop = actionInfo == actions.stand ||
            actionCode == Mir2OriginalProtocol.SM_WALK ||
            actionCode == Mir2OriginalProtocol.SM_RUN ||
            actionCode == Mir2OriginalProtocol.SM_BACKSTEP ||
            actionCode == Mir2OriginalProtocol.SM_ALIVE;
        long actionStart = actor.animationStartTime(now);
        boolean oneShot = actionCode == Mir2OriginalProtocol.SM_THROW ||
            actionCode == Mir2OriginalProtocol.SM_FIRE_HIT ||
            actionCode == Mir2OriginalProtocol.SM_HIT ||
            actionCode == Mir2OriginalProtocol.SM_HEAVY_HIT ||
            actionCode == Mir2OriginalProtocol.SM_BIG_HIT ||
            actionCode == Mir2OriginalProtocol.SM_SPELL ||
            actionCode == Mir2OriginalProtocol.SM_POWER_HIT ||
            actionCode == Mir2OriginalProtocol.SM_LONG_HIT ||
            actionCode == Mir2OriginalProtocol.SM_STRUCK;
        if (oneShot && now - actionStart >= actionInfo.frame * actionInfo.frameTime) {
            actor.setAction(Mir2OriginalProtocol.SM_TURN, actor.direction, now);
            actionCode = Mir2OriginalProtocol.SM_TURN;
            actionInfo = actions.stand;
            actionStart = now;
            loop = true;
        }
        int frame = Mir2MonsterActions.frameIndex(actionInfo, actor.direction, now, actionStart, loop);
        if (frame < 0) return;
        if (actionCode == Mir2OriginalProtocol.SM_WALK || actionCode == Mir2OriginalProtocol.SM_RUN) {
            actor.setMoveDurationMs(Math.max(1, actions.walk.frame * actions.walk.frameTime));
        }
        ensureExtraLibrary("npc");
        Mir2WixWilReader library = libraries.get("npc");
        if (library == null) return;
        int imageIndex = Mir2MonsterActions.getNpcOffset(appearance) + frame;
        Bitmap bitmap = texture(library, "npc", imageIndex);
        if (bitmap == null) return;
        PointF base = camera.worldToLogical(actor.renderX(now), actor.renderY(now) - 1f);
        drawActorBitmap(c, bitmap, library, imageIndex, base.x, base.y);
        drawWorldActorName(c, actor.name, base.x, base.y, bitmap);
    }

    private void drawMonsterWorldActor(Canvas c, Mir2WorldActor actor, long now) {
        int appearance = actor.appearance();
        int fileNumber = appearance / 10;
        // Delphi resource slot 0 is stored as Mon1.wzl/Mon1.wzx on disk.
        String key = fileNumber == 80 ? "dragon" : (fileNumber == 90 ? "effect" : "mon" + (fileNumber + 1));
        Mir2MonsterActions.MonsterAction actions = Mir2MonsterActions.forRace(actor.race(), appearance);
        int actionCode = actor.animationAction(now);
        Mir2MonsterActions.ActionInfo actionInfo = monsterActionInfo(actions, actionCode);
        if (actionInfo == null || actionInfo.frame <= 0) return;
        boolean loop = actionCode == Mir2OriginalProtocol.SM_TURN ||
            actionCode == Mir2OriginalProtocol.SM_WALK || actionCode == Mir2OriginalProtocol.SM_RUN;
        int frame = Mir2MonsterActions.frameIndex(actionInfo, actor.direction, now,
            actor.animationStartTime(now), loop);
        if (frame < 0) return;
        if (actionCode == Mir2OriginalProtocol.SM_WALK || actionCode == Mir2OriginalProtocol.SM_RUN) {
            actor.setMoveDurationMs(Math.max(1, actions.walk.frame * actions.walk.frameTime));
        }
        ensureExtraLibrary(key);
        Mir2WixWilReader library = libraries.get(key);
        if (library == null && fileNumber >= 0 && fileNumber < 28) {
            ensureExtraLibrary("mon1");
            library = libraries.get("mon1");
            key = "mon1";
        }
        if (library == null) return;
        int imageIndex = Mir2MonsterActions.getMonOffset(appearance) + frame;
        Bitmap bitmap = texture(library, key, imageIndex);
        if (bitmap == null) return;
        PointF base = camera.worldToLogical(actor.renderX(now), actor.renderY(now) - 1f);
        drawActorBitmap(c, bitmap, library, imageIndex, base.x, base.y);
        drawWorldActorName(c, actor.name, base.x, base.y, bitmap);
    }

    private Mir2MonsterActions.ActionInfo monsterActionInfo(
        Mir2MonsterActions.MonsterAction actions, int actionCode) {
        if (actions == null) return null;
        switch (actionCode) {
            case Mir2OriginalProtocol.SM_WALK:
            case Mir2OriginalProtocol.SM_RUN:
            case Mir2OriginalProtocol.SM_BACKSTEP: return actions.walk;
            case Mir2OriginalProtocol.SM_THROW:
            case Mir2OriginalProtocol.SM_FIRE_HIT:
            case Mir2OriginalProtocol.SM_HIT:
            case Mir2OriginalProtocol.SM_HEAVY_HIT:
            case Mir2OriginalProtocol.SM_BIG_HIT:
            case Mir2OriginalProtocol.SM_SPELL:
            case Mir2OriginalProtocol.SM_POWER_HIT:
            case Mir2OriginalProtocol.SM_LONG_HIT: return actions.attack;
            case Mir2OriginalProtocol.SM_STRUCK: return actions.struck;
            case Mir2OriginalProtocol.SM_DEATH: return actions.die;
            case Mir2OriginalProtocol.SM_SKELETON:
            case Mir2OriginalProtocol.SM_NOW_DEATH: return actions.death;
            default: return actions.stand;
        }
    }

    private void drawWorldActorName(Canvas c, String name, float x, float y, Bitmap bitmap) {
        if (name == null || name.isEmpty()) return;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        paint.setTextSize(12f * scale);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setShadowLayer(2f * scale, scale, scale, Color.BLACK);
        c.drawText(name, x + (bitmap == null ? 24f : bitmap.getWidth() * scale / 2f), y - 4f * scale, paint);
        paint.clearShadowLayer();
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void drawPlayer(Canvas c,long now) {
        // Delphi THumActor.DrawChr: body, hair and weapon are independent WIL/WZL
        // layers with their own frame anchors and WORDER-controlled weapon depth.
        PointF base=camera.worldToLogical(playerX,playerY-1f);
        float x=base.x,y=base.y;
        Mir2ActorAnimation.Action action = playerAction == 2
                ? Mir2ActorAnimation.Action.RUN
                : (playerAction == 1 ? Mir2ActorAnimation.Action.WALK : Mir2ActorAnimation.Action.STAND);
        long actionNow = playerActionFinished && !playerActionAcked
                ? moveStartTick + moveDurationMs - 1L : now;
        int frame = Mir2ActorAnimation.INSTANCE.frameIndex(actionNow, action, facing,
                movementActionStartedAt, 0L);
        if(frame<0 || frame>=600) return;

        int bodyFileIndex=(playerDress-playerSex)/2;
        Mir2WixWilReader bodyLibrary=bodyFileIndex>=50?libraries.get("hum"+bodyFileIndex):hum;
        String bodyKey=bodyFileIndex>=50?"hum"+bodyFileIndex:"hum";
        int bodyIndex=bodyFileIndex>=50?600*playerSex+frame:600*playerDress+frame;

        int hairIndex=-1;
        if(hair!=null && hair.imageCount()>0) {
            int hairCount=hair.imageCount()/600/2;
            int hairStyle=Math.min(playerHair,Math.max(0,hairCount-1));
            hairStyle*=2;
            if(hairStyle>1) hairIndex=600*(hairStyle+playerSex)+frame;
        }

        int weaponFileIndex=(playerWeapon-playerSex)/2;
        Mir2WixWilReader weaponLibrary=weaponFileIndex>=100?libraries.get("weapon"+weaponFileIndex):weapon;
        String weaponKey=weaponFileIndex>=100?"weapon"+weaponFileIndex:"weapon";
        int weaponIndex=weaponFileIndex>=100?600*playerSex+frame:600*playerWeapon+frame;
        boolean hasWeapon=playerWeapon>=2 && weaponLibrary!=null;

        boolean weaponBehind=Mir2WeaponLayerOrder.isBehind(playerSex,frame);
        if(hasWeapon && weaponBehind) drawActorLayer(c,weaponLibrary,weaponKey,weaponIndex,x,y);
        Bitmap body=bodyLibrary==null?null:texture(bodyLibrary,bodyKey,bodyIndex);
        Mir2WixWilReader bodyInfoLibrary=bodyLibrary;
        int bodyInfoIndex=bodyIndex;
        if(body==null && hum!=null) {
            // Delphi THumActor.LoadSurface falls back to GetWHumImg(0, sex, frame).
            body=texture(hum,"hum",frame);
            bodyInfoLibrary=hum;
            bodyInfoIndex=frame;
        }
        if(body!=null && bodyInfoLibrary!=null)
            drawActorBitmap(c,body,bodyInfoLibrary,bodyInfoIndex,x,y);
        if(hairIndex>=0 && hair!=null) drawActorLayer(c,hair,"hair",hairIndex,x,y);
        if(hasWeapon && !weaponBehind) drawActorLayer(c,weaponLibrary,weaponKey,weaponIndex,x,y);
    }

    private void drawActorLayer(Canvas c,Mir2WixWilReader library,String key,int index,float x,float y) {
        Bitmap bitmap=texture(library,key,index);
        if(bitmap!=null) drawActorBitmap(c,bitmap,library,index,x,y);
    }

    private void drawActorBitmap(Canvas c,Bitmap bitmap,Mir2WixWilReader library,int index,float x,float y) {
        Mir2WixWilReader.Image info=null;
        try { info=library.imageInfo(index); } catch(Exception ignored) {}
        float px=info==null?0:Mir2FramePlacement.actorOffsetX(info.px,scale);
        float py=info==null?0:Mir2FramePlacement.actorOffsetY(info.py,scale);
        c.drawBitmap(bitmap,x+px,y+py,null);
    }

    private void drawJoystick(Canvas c) {
        float bx=joyBaseX>0?joyBaseX:Mir2UiAnchors.JOYSTICK_CENTER_X;
        float by=joyBaseY>0?joyBaseY:Mir2UiAnchors.JOYSTICK_CENTER_Y;
        float radius=Mir2UiAnchors.JOYSTICK_VISUAL_RADIUS;
        paint.setStyle(Paint.Style.FILL);paint.setColor(0x55333333);c.drawCircle(bx,by,radius,paint);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2);paint.setColor(0xAAE8D2A0);c.drawCircle(bx,by,radius,paint);
        float kx=joystickHeld?joyX:bx, ky=joystickHeld?joyY:by;
        paint.setStyle(Paint.Style.FILL);paint.setColor(0xBBE8D2A0);c.drawCircle(kx,ky,22f,paint);
        paint.setStyle(Paint.Style.FILL);
    }
    /** Explicit walk/run mode control; joystick magnitude changes direction only. */
    private void drawRunToggle(Canvas c) {
        RectF bounds=Mir2UiAnchors.runToggleBounds();
        float left=bounds.left, top=bounds.top, w=bounds.width(), h=bounds.height();
        float density=1f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(runMode?0xCC6B4525:0xCC343A31);
        c.drawRoundRect(left,top,left+w,top+h,10*density,10*density,paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2*density);
        paint.setColor(0xFFE8D2A0);
        c.drawRoundRect(left,top,left+w,top+h,10*density,10*density,paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.WHITE);
        paint.setTextSize(15*density);
        paint.setTextAlign(Paint.Align.CENTER);
        c.drawText(runMode?"跑步模式":"走路模式",left+w/2,top+h/2+5*density,paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void updateJoystickVector(float dx, float dy) {
        movement.setVector(dx,dy,58f);
        // Share the same inverse isometric projection as continuous movement.
        if(movement.isActive()) facing=movement.direction();
    }

    @Override public boolean onTouchEvent(android.view.MotionEvent e) {
        if (viewport.physicalWidth() != getWidth() || viewport.physicalHeight() != getHeight()) {
            viewport.configure(getWidth(), getHeight(), getResources().getDisplayMetrics().density);
        }
        float logicalX=viewport.physicalToLogicalX(e.getX());
        float logicalY=viewport.physicalToLogicalY(e.getY());
        if(e.getAction()==MotionEvent.ACTION_DOWN) {
            if(!viewport.containsPhysical(e.getX(),e.getY())) return true;
            if(Mir2UiAnchors.backHitBounds().contains(logicalX,logicalY)){if(onExit!=null)onExit.run();return true;}
            if(Mir2UiAnchors.runToggleHitBounds().contains(logicalX,logicalY)) {
                runMode=!runMode;
                invalidate();
                return true;
            }
            // Hit-test uses the same logical joystick anchor as rendering.
            float baseX=Mir2UiAnchors.JOYSTICK_CENTER_X, baseY=Mir2UiAnchors.JOYSTICK_CENTER_Y;
            float dx=logicalX-baseX, dy=logicalY-baseY;
            float hitRadius=Mir2UiAnchors.JOYSTICK_HIT_RADIUS;
            if(dx*dx+dy*dy>hitRadius*hitRadius) return false;
            joyBaseX=baseX;joyBaseY=baseY;joystickHeld=true;joyX=logicalX;joyY=logicalY;
            updateJoystickVector(joyX-joyBaseX,joyY-joyBaseY);
            invalidate();return true;
        }
        if(e.getAction()==MotionEvent.ACTION_MOVE && joystickHeld) {
            // Keep the rendered thumb inside its circular travel area even when the
            // finger leaves the viewport; movement and visuals use the same clamped vector.
            float dx=logicalX-joyBaseX, dy=logicalY-joyBaseY;
            float distance=(float)Math.hypot(dx,dy);
            float maxRadius=Mir2UiAnchors.JOYSTICK_VISUAL_RADIUS;
            if(distance>maxRadius && distance>0f) { dx=dx*maxRadius/distance; dy=dy*maxRadius/distance; }
            joyX=joyBaseX+dx;joyY=joyBaseY+dy;
            updateJoystickVector(joyX-joyBaseX,joyY-joyBaseY);invalidate();return true;
        }
        if(e.getAction()==MotionEvent.ACTION_UP || e.getAction()==MotionEvent.ACTION_CANCEL) {
            joystickHeld=false;movement.release();invalidate();return true;
        }
        return true;
    }
}