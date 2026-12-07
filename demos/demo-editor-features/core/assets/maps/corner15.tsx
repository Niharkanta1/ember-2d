<?xml version="1.0" encoding="UTF-8"?>
<!-- Corner Wang set sample (the "2x2" style: 15 grass tiles plus all-dirt). Tile id bits: top-left 1,
     top-right 2, bottom-right 4, bottom-left 8 = grass. Tiles 0 and 15 are the terrain markers. -->
<tileset version="1.10" tiledversion="1.11.0" name="corner15" tilewidth="16" tileheight="16" tilecount="16" columns="4">
 <image source="corner15.png" width="64" height="64"/>
 <tile id="0">
  <properties>
   <property name="terrain" value="dirt"/>
  </properties>
 </tile>
 <tile id="15">
  <properties>
   <property name="terrain" value="grass"/>
  </properties>
 </tile>
 <wangsets>
  <wangset name="meadow" type="corner" tile="-1">
   <wangcolor name="dirt" color="#92623c" tile="0" probability="1"/>
   <wangcolor name="grass" color="#5ca846" tile="15" probability="1"/>
   <wangtile tileid="0" wangid="0,1,0,1,0,1,0,1"/>
   <wangtile tileid="1" wangid="0,1,0,1,0,1,0,2"/>
   <wangtile tileid="2" wangid="0,2,0,1,0,1,0,1"/>
   <wangtile tileid="3" wangid="0,2,0,1,0,1,0,2"/>
   <wangtile tileid="4" wangid="0,1,0,2,0,1,0,1"/>
   <wangtile tileid="5" wangid="0,1,0,2,0,1,0,2"/>
   <wangtile tileid="6" wangid="0,2,0,2,0,1,0,1"/>
   <wangtile tileid="7" wangid="0,2,0,2,0,1,0,2"/>
   <wangtile tileid="8" wangid="0,1,0,1,0,2,0,1"/>
   <wangtile tileid="9" wangid="0,1,0,1,0,2,0,2"/>
   <wangtile tileid="10" wangid="0,2,0,1,0,2,0,1"/>
   <wangtile tileid="11" wangid="0,2,0,1,0,2,0,2"/>
   <wangtile tileid="12" wangid="0,1,0,2,0,2,0,1"/>
   <wangtile tileid="13" wangid="0,1,0,2,0,2,0,2"/>
   <wangtile tileid="14" wangid="0,2,0,2,0,2,0,1"/>
   <wangtile tileid="15" wangid="0,2,0,2,0,2,0,2"/>
  </wangset>
 </wangsets>
</tileset>
