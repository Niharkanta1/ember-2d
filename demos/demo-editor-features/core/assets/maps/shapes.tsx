<?xml version="1.0" encoding="UTF-8"?>
<!-- Tile Shapes demo tileset (F-067). Shapes are drawn per tile in Tiled's Tile Collision Editor and tagged with
     a "use" property (collision, occluder, nav) or the object's class. Row 1 holds the demo's sprites. -->
<tileset version="1.10" tiledversion="1.11.0" name="shapes" tilewidth="16" tileheight="16" tilecount="16" columns="8">
 <image source="shapes.png" width="128" height="32"/>
 <!-- stone: a whole solid cell -->
 <tile id="0">
  <properties>
   <property name="solid" type="bool" value="true"/>
  </properties>
 </tile>
 <!-- slope rising to the right; flip it horizontally for one going down -->
 <tile id="1">
  <objectgroup draworder="index">
   <object id="1" type="collision" x="0" y="16">
    <properties>
     <property name="use" value="collision,occluder,nav"/>
    </properties>
    <polygon points="0,0 16,-16 16,0"/>
   </object>
  </objectgroup>
 </tile>
 <!-- half block -->
 <tile id="2">
  <objectgroup draworder="index">
   <object id="1" type="collision" x="0" y="8" width="16" height="8">
    <properties>
     <property name="use" value="collision,occluder,nav"/>
    </properties>
   </object>
  </objectgroup>
 </tile>
 <!-- round rock -->
 <tile id="3">
  <objectgroup draworder="index">
   <object id="1" type="collision" x="2" y="2" width="12" height="12">
    <properties>
     <property name="use" value="collision,occluder,nav"/>
    </properties>
    <ellipse/>
   </object>
  </objectgroup>
 </tile>
 <!-- thin pillar: casts a thin shadow and blocks the lamp's path, but crates pass behind it -->
 <tile id="4">
  <objectgroup draworder="index">
   <object id="1" type="occluder" x="5" y="0" width="6" height="16">
    <properties>
     <property name="use" value="occluder,nav"/>
    </properties>
   </object>
  </objectgroup>
 </tile>
 <!-- one-way plank on the top quarter -->
 <tile id="5">
  <objectgroup draworder="index">
   <object id="1" type="collision" x="0" y="0" width="16" height="4">
    <properties>
     <property name="oneWay" type="bool" value="true"/>
    </properties>
   </object>
  </objectgroup>
 </tile>
</tileset>
