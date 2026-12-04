$ErrorActionPreference = 'Stop'
$rulesPath = Join-Path (Get-Location) 'firestore.rules'
$addendumPath = Join-Path $PSScriptRoot 'firestore.rent.rules.addendum'

if (-not (Test-Path $rulesPath)) {
    throw "firestore.rules was not found. Run this script from the SplitStay repository root."
}
if (-not (Test-Path $addendumPath)) {
    throw "firestore.rent.rules.addendum was not found beside this script."
}

$rules = Get-Content -Raw -Path $rulesPath
$marker = '      // OWNER UPI PAYMENT PROFILES'
if ($rules.Contains('PHASE 3: RECURRING CALENDAR-MONTH RENT LEDGER')) {
    throw 'Rent rules already appear to be installed. No changes were made.'
}
$markerIndex = $rules.IndexOf($marker)
if ($markerIndex -lt 0) {
    throw 'Could not find the expected Owner UPI Payment Profiles marker in firestore.rules. No changes were made.'
}
$bookingStart = $rules.IndexOf('    match /bookings/{bookingId}')
if ($bookingStart -lt 0 -or $markerIndex -lt $bookingStart) {
    throw 'Could not safely locate the bookings rules section. No changes were made.'
}
$insertAt = $rules.LastIndexOf('      allow delete: if false;', $markerIndex)
if ($insertAt -lt $bookingStart) {
    throw 'Could not locate the end of the booking subcollection rules. No changes were made.'
}
$addendum = Get-Content -Raw -Path $addendumPath
$updated = $rules.Insert($insertAt, $addendum + "`r`n")
Copy-Item $rulesPath "$rulesPath.phase3-backup" -Force
[System.IO.File]::WriteAllText($rulesPath, $updated, [System.Text.UTF8Encoding]::new($false))
Write-Host 'Rent rules inserted. Backup: firestore.rules.phase3-backup'