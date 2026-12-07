<?xml version="1.0" encoding="UTF-8"?>
<!-- wang16 sample: tile id = mask (N 1, E 2, S 4, W 8); tile 15 is the terrain's marker, tile 16 the
     floor. Table: tiles/edge16.autotile.json. -->
<tileset version="1.10" tiledversion="1.11.0" name="edge16" tilewidth="16" tileheight="16" tilecount="20" columns="4">
 <image source="edge16.png" width="64" height="80"/>
 <tile id="15">
  <properties>
   <property name="terrain" value="path"/>
  </properties>
 </tile>
</tileset>
