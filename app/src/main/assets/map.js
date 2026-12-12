'use strict';
const map = L.map('map', { worldCopyJump:true }).setView([51.1, 10.1], 6);
map.attributionControl.setPrefix(false);
const tiles = L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
  maxZoom:19, updateWhenIdle:true, keepBuffer:0,
  attribution:'© <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
}).addTo(map);
const issue = document.querySelector('#issue');
tiles.on('tileerror', () => { issue.hidden = false; });
tiles.on('tileload', () => { issue.hidden = true; });
const pin = L.divIcon({className:'', html:'<div class="pin"></div>', iconSize:[30,36], iconAnchor:[15,36]});
let marker, routeLine, liveDot, candidateDot;
function showCandidate(lat,lon,center) {
  if(candidateDot){candidateDot.remove();candidateDot=null;}
  if(lat===null)return;
  candidateDot=L.circleMarker([lat,lon],{radius:10,color:'#a14b08',weight:3,fillColor:'#ffb76a',fillOpacity:.9,interactive:false}).addTo(map);
  if(center)map.setView([lat,lon],Math.max(14,map.getZoom()));
}
let pointTitle='Selected location';
function choose(latlng) {
  const pos = latlng.wrap();
  showPoint(pos.lat, pos.lng, false);
  Ortspunkt.picked(pos.lat, pos.lng);
}
function showPoint(lat, lng, center) {
  if (marker) marker.setLatLng([lat, lng]);
  else {
    marker = L.marker([lat,lng], {draggable:true, icon:pin, title:pointTitle}).addTo(map);
    marker.on('dragend', () => choose(marker.getLatLng()));
  }
  if (center) map.setView([lat,lng], Math.max(15, map.getZoom()));
}
function setLanguage(labels, language) {
  document.documentElement.lang=language;
  document.getElementById('map').setAttribute('aria-label',labels[0]);
  issue.textContent=labels[1]; pointTitle=labels[2];
  const buttons=document.querySelectorAll('.leaflet-control-zoom a');
  buttons.forEach((b,i)=>{ b.title=labels[3+i]; b.setAttribute('aria-label',labels[3+i]); });
}
function drawRoute(points, fit) {
  if(routeLine){routeLine.remove();routeLine=null;}
  if(points.length<2)return;
  const path=[];
  for(const [lat,originalLon] of points){
    let lon=originalLon;
    if(path.length) lon+=360*Math.round((path[path.length-1][1]-lon)/360);
    path.push([lat,lon]);
  }
  routeLine=L.polyline(path,{color:'#006951',weight:5,opacity:.85,interactive:false}).addTo(map);
  if(fit)map.fitBounds(routeLine.getBounds(),{padding:[24,24],maxZoom:17});
}
function showLive(lat,lon) {
  if(lat===null){if(liveDot){liveDot.remove();liveDot=null;}return;}
  if(routeLine)lon+=360*Math.round((routeLine.getBounds().getCenter().lng-lon)/360);
  if(!liveDot) liveDot=L.circleMarker([lat,lon],{radius:8,color:'white',weight:3,fillColor:'#1666bf',fillOpacity:1,interactive:false}).addTo(map);
  else liveDot.setLatLng([lat,lon]);
}
map.on('click', event => choose(event.latlng));
