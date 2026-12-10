(function(){
"use strict";
/* ============================================================
   CashCode login page script (login.html).
   Handles log in, sign up and OTP verification, then sends the
   browser to index.html (the dashboard). All checks run in the
   Java backend; this script only sends requests and shows text.
   ============================================================ */

var authMode = "login";   // "login" | "signup"
var pendingEmail = null;
var token = localStorage.getItem("cashcode-token") || "";

function $(id){ return document.getElementById(id); }
function api(path, options){
  var opts = options || {};
  opts.headers = {"Content-Type":"application/json"};
  if(token) opts.headers["X-Auth-Token"] = token;
  if(opts.body && typeof opts.body!=="string") opts.body = JSON.stringify(opts.body);
  return fetch(path, opts).then(function(r){
    return r.json().catch(function(){ return {}; }).then(function(j){
      if(!r.ok) throw new Error(j && j.error ? j.error : "Request failed ("+r.status+")");
      return j;
    });
  });
}
function authMsg(text, ok){
  var m = $("auth-msg");
  m.textContent = text || "";
  m.className = "auth-msg show " + (ok ? "ok" : "err");
}
function authClear(){ $("auth-msg").className = "auth-msg"; }
function setAuthMode(m){
  authMode = m; authClear();
  $("tab-login").classList.toggle("active", m==="login");
  $("tab-signup").classList.toggle("active", m==="signup");
  $("auth-submit").innerHTML = (m==="login" ? "Log in" : "Create account") + " <span>\u2192</span>";
  $("auth-password").placeholder = m==="login" ? "Your password" : "At least 6 characters";
}

$("tab-login").addEventListener("click", function(){ setAuthMode("login"); });
$("tab-signup").addEventListener("click", function(){ setAuthMode("signup"); });

$("auth-form").addEventListener("submit", function(e){
  e.preventDefault();
  authClear();
  var email = $("auth-email").value.trim();
  var password = $("auth-password").value;
  $("auth-submit").disabled = true;
  var call = authMode==="login"
    ? api("/api/login", {method:"POST", body:{email:email, password:password}})
    : api("/api/register", {method:"POST", body:{email:email, password:password}});
  call.then(function(j){
    pendingEmail = j.email || email;
    var note = j.message || ("We sent a 6-digit code to "+pendingEmail+".");
    if(j.devCode) note += " DEV code: " + j.devCode;
    $("otp-note").textContent = note;
    $("auth-step-credentials").style.display = "none";
    $("auth-step-otp").style.display = "";
    $("otp-code").focus();
  }).catch(function(err){
    authMsg(err.message, false);
  }).finally(function(){
    $("auth-submit").disabled = false;
  });
});

$("otp-form").addEventListener("submit", function(e){
  e.preventDefault();
  authClear();
  api("/api/verify-otp", {method:"POST", body:{email:pendingEmail, code:$("otp-code").value.trim()}}).then(function(j){
    localStorage.setItem("cashcode-token", j.token);
    window.location.href = "/";   // go to the dashboard page
  }).catch(function(err){ authMsg(err.message, false); });
});

$("resend").addEventListener("click", function(){
  authClear();
  api("/api/resend-otp", {method:"POST", body:{email:pendingEmail}}).then(function(j){
    var m = j.message || "A new code was sent.";
    if(j.devCode) m += " DEV code: " + j.devCode;
    authMsg(m, true);
  }).catch(function(err){ authMsg(err.message, false); });
});

$("back").addEventListener("click", function(){
  $("auth-step-otp").style.display = "none";
  $("auth-step-credentials").style.display = "";
  authClear();
});

/* TEMPORARY demo bypass: straight into the dashboard, no login. */
$("demo-bypass").addEventListener("click", function(){
  authClear();
  api("/api/demo-login", {method:"POST"}).then(function(j){
    localStorage.setItem("cashcode-token", j.token);
    window.location.href = "/";
  }).catch(function(err){ authMsg(err.message, false); });
});

/* Already logged in? Skip straight to the dashboard. */
if(token){
  api("/api/me").then(function(){ window.location.href = "/"; })
    .catch(function(){ localStorage.removeItem("cashcode-token"); });
}
})();
