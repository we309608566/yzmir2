package com.example.mir2tester;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.os.SystemClock;
import androidx.documentfile.provider.DocumentFile;
import java.io.*;
import java.util.*;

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
    private Mir2WixWilReader tiles, smtiles, objects, hum;
    private final LinkedHashMap<String, Bitmap> cache = new LinkedHashMap<>(128,0.75f,true);
    private long cachedBitmapBytes;
    private static final long MAX_BITMAP_CACHE_BYTES = 64L*1024L*1024L;
    private final Map<String, Mir2WixWilReader> libraries = new HashMap<>();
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
    private boolean awaitingMoveAck;
    private int lastMovementAction = -1;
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
            DocumentFile mapFile = null;
            if (!serverMapName.isEmpty()) {
                String requestedMap = serverMapName.toLowerCase(Locale.ROOT).endsWith(".map")
                    ? serverMapName : serverMapName + ".map";
                mapFile = find(files, requestedMap);
            }
            if (mapFile == null) mapFile = find(files, "0.map");
            if (mapFile == null) {
                for (DocumentFile f : files) if (f.getName()!=null && f.getName().toLowerCase(Locale.ROOT).endsWith(".map")) { mapFile=f; break; }
            }
            if (mapFile == null) throw new IOException("没有找到 Map/0.map 或其他 .map 文件");
            Mir2MapReader.MapData loadedMap;
            try (InputStream in = getContext().getContentResolver().openInputStream(mapFile.getUri())) {
                if (in == null) throw new IOException("无法打开 " + mapFile.getName());
                loadedMap = Mir2MapReader.read(in, 64L*1024*1024);
            }
            // The 10th-anniversary Bicheng map is 700x700 and its classic
            // entry point is (350,245), not the geometric map center (350,350).
            // Other maps retain a safe center-based fallback until their spawn
            // metadata is decoded from the original client configuration.
            int defaultSpawnX = (loadedMap.width == 700 && loadedMap.height == 700) ? 350 : loadedMap.width / 2;
            int defaultSpawnY = (loadedMap.width == 700 && loadedMap.height == 700) ? 245 : loadedMap.height / 2;
            int spawnX = serverSpawnX >= 0 ? serverSpawnX : defaultSpawnX;
            int spawnY = serverSpawnY >= 0 ? serverSpawnY : defaultSpawnY;
            float[] spawn = findNearestWalkable(loadedMap, spawnX, spawnY);
            facing = serverDirection;
            playerX = spawn[0];
            playerY = spawn[1];
            tiles = openLibrary(files, "tiles");
            smtiles = openLibrary(files, "smtiles");
            objects = openLibrary(files, "objects");
            hum = openLibrary(files, "hum");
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
                    + " · objects " + (objects!=null) + " · hum " + (hum!=null);
            // Delphi m_nAniCount starts at zero when the scene is initialized.
            sceneAnimationEpoch=SystemClock.uptimeMillis();
            // Publish the completed scene only after map data and its libraries are ready.
            map = loadedMap;
        } catch (Exception e) {
            status = "资源加载失败：" + e.getMessage();
        }
        postInvalidate();
    }

    /** Pick the closest walkable tile without allocating one object per visited map cell. */
    private static float[] findNearestWalkable(Mir2MapReader.MapData data, int startX, int startY) {
        int sx=Math.max(0,Math.min(data.width-1,startX));
        int sy=Math.max(0,Math.min(data.height-1,startY));
        int cellCount=data.width*data.height;
        boolean[] seen=new boolean[cellCount];
        int[] queue=new int[cellCount];
        int head=0,tail=0;
        int start=sy*data.width+sx;
        queue[tail++]=start;
        seen[start]=true;
        final int[] dx={0,1,0,-1,1,1,-1,-1};
        final int[] dy={-1,0,1,0,-1,1,1,-1};
        while(head<tail) {
            int cell=queue[head++];
            int x=cell%data.width, y=cell/data.width;
            Mir2MapReader.Tile tile=data.at(x,y);
            if(tile!=null && tile.canStand) return new float[]{x,y};
            for(int i=0;i<8;i++) {
                int nx=x+dx[i], ny=y+dy[i];
                if(nx>=0 && nx<data.width && ny>=0 && ny<data.height) {
                    int nextCell=ny*data.width+nx;
                    if(!seen[nextCell]) {
                        seen[nextCell]=true;
                        queue[tail++]=nextCell;
                    }
                }
            }
        }
        return new float[]{sx,sy};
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
    private Mir2WixWilReader openLibrary(List<DocumentFile> files, String key) {
        String wixName=key+".wix", wilName=key+".wil";
        DocumentFile wix=find(files,wixName), wil=find(files,wilName);
        if (wix==null || wil==null) return null;
        try {
            byte[] ix=readAll(wix,32*1024*1024);
            // DocumentFile URIs may be content:// SAF references; getUri().getPath()
            // is not a filesystem path. Stage the selected WIL into app-private cache,
            // then let the decoder memory-map that real file to avoid a full heap copy.
            File wilPath=stageWilInCache(wil,key);
            Mir2WixWilReader lib=Mir2WixWilReader.open(ix,wilPath,Mir2Palette.rgba());
            libraries.put(key,lib);
            return lib;
        } catch(Exception e) { status=key+" 素材库读取失败："+e.getMessage(); return null; }
    }
    private File stageWilInCache(DocumentFile source,String key) throws IOException {
        File dir=new File(getContext().getCacheDir(),"mir2-wil");
        if(!dir.isDirectory() && !dir.mkdirs()) throw new IOException("无法创建 WIL 缓存目录");
        long length=source.length();
        long modified=source.lastModified();
        String safeKey=key.replaceAll("[^A-Za-z0-9_-]","_");
        File target=new File(dir,safeKey+"-"+length+"-"+modified+".wil");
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
                if(copied>Integer.MAX_VALUE) throw new IOException("WIL 文件超过 2GB 地址空间限制");
                out.write(buffer,0,count);
            }
            out.flush();
            if(length>=0 && copied!=length) throw new IOException("WIL 文件复制不完整："+copied+"/"+length);
        } catch(IOException e) {
            temp.delete();
            throw e;
        }
        if(target.exists() && !target.delete()) { temp.delete(); throw new IOException("无法替换 WIL 缓存"); }
        if(!temp.renameTo(target)) { temp.delete(); throw new IOException("无法完成 WIL 缓存写入"); }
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
        float dt=Math.min(0.05f,(now-lastFrame)/1000f); lastFrame=now;
        boolean running = movement.isActive() && runMode;
        int movementAction = !movement.isActive() ? 0 : (running ? 2 : 1);
        if (movementAction != lastMovementAction) {
            lastMovementAction = movementAction;
            movementActionStartedAt = now;
        }
        // The server owns actor coordinates. Apply only acknowledged SM_TURN/SM_WALK/
        // SM_RUN/SM_MOVE_FAIL updates; the virtual stick sends original CM_WALK/CM_RUN.
        long serverSequence = Mir2GameSession.updateSequence;
        if (serverSequence != lastServerSequence) {
            if (Mir2GameSession.playerX >= 0 && Mir2GameSession.playerY >= 0) {
                playerX = Mir2GameSession.playerX;
                playerY = Mir2GameSession.playerY;
                facing = Mir2GameSession.direction;
            }
            lastServerSequence = serverSequence;
            awaitingMoveAck = false;
        }
        if (map != null && movement.isActive()) {
            if (awaitingMoveAck && now - lastMoveSendTick > 1000L) awaitingMoveAck = false;
            if (!awaitingMoveAck && now - lastMoveSendTick >= 100L) {
                int direction = movement.direction();
                float mapVX = movement.getMapVelocityX(1f);
                float mapVY = movement.getMapVelocityY(1f);
                int dx = mapVX > 0.25f ? 1 : (mapVX < -0.25f ? -1 : 0);
                int dy = mapVY > 0.25f ? 1 : (mapVY < -0.25f ? -1 : 0);
                int cellX = Math.round(playerX);
                int cellY = Math.round(playerY);
                Mir2MapReader.Tile first = map.at(cellX + dx, cellY + dy);
                if (first != null && first.canStand) {
                    boolean canRun = runMode;
                    if (canRun) {
                        Mir2MapReader.Tile second = map.at(cellX + dx * 2, cellY + dy * 2);
                        canRun = second != null && second.canStand;
                    }
                    if (Mir2GameSession.sendMove(canRun, direction)) {
                        facing = direction;
                        awaitingMoveAck = true;
                        lastMoveSendTick = now;
                    }
                }
            }
            postInvalidateOnAnimation();
        }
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

    /** Paint tall front objects in map-Y order, interleaving the player. */
    private void drawObjectActorPass(Canvas canvas,int left,int right,int top,int bottom,long now) {
        boolean playerDrawn=false;
        for(int y=top;y<=bottom;y++) {
            // The Delphi painter draws objects for row j, then actors whose
            // m_nRy matches that row. Therefore a same-row object precedes actor.
            if(!playerDrawn && Mir2SceneDepth.actorBeforeObject(playerY,y)) {
                drawPlayer(canvas,now);
                playerDrawn=true;
            }
            for(int x=left;x<=right;x++) {
                Mir2MapReader.Tile tile=map.at(x,y);
                PointF p=camera.worldToLogical(x,y);
                // Tall/non-cell front objects are interleaved with the actor by map row.
                drawObjectLayer(canvas,tile,x,y,p.x,p.y,now,false);
            }
        }
        if(!playerDrawn) drawPlayer(canvas,now);
    }

    private void drawPlayer(Canvas c,long now) {
        // Delphi TActor.DrawChr places the body at dx+m_nPx, dy+m_nPy;
        // dx/dy are the map cell origin one row above the standing tile.
        PointF base=camera.worldToLogical(playerX,playerY-1f);
        float x=base.x,y=base.y;
        if(hum!=null) {
            Mir2ActorAnimation.Action action = !movement.isActive()
                    ? Mir2ActorAnimation.Action.STAND
                    : (runMode ? Mir2ActorAnimation.Action.RUN : Mir2ActorAnimation.Action.WALK);
            int frame = Mir2ActorAnimation.INSTANCE.frameIndex(now, action, facing,
                    movement.isActive() ? movementActionStartedAt : 0L, 0L);
            // Delphi/mirgo human body frame: HumanFrame * Dress + actionFrame.
            int index = 600 * playerDress + frame;
            Bitmap b=texture(hum,"hum",index);
            if(b!=null){Mir2WixWilReader.Image info=null;try{info=hum.imageInfo(index);}catch(Exception ignored){}
                float px=info==null?0:Mir2FramePlacement.actorOffsetX(info.px,scale);
                float py=info==null?0:Mir2FramePlacement.actorOffsetY(info.py,scale);
                c.drawBitmap(b,x+px,y+py,null);}
        }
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