# STEP 4-3: Windows 로컬 통합 실행

이 절차는 2026-11-03에 별도로 만든 PostgreSQL 16 컨테이너 `moagonggu-step43-pg-20261103`와 볼륨 `moagonggu-step43-data-20261103`만 사용합니다. 기존 개발 DB, Docker 컨테이너, 볼륨에는 연결하거나 초기화하지 않았습니다. Docker Compose는 필요하지 않아 추가하지 않았습니다.

## 시작 전 확인

PowerShell에서 프로젝트 루트로 이동하고 Docker Desktop이 실행 중인지 확인합니다.

```powershell
Set-Location C:\Users\user1\moagonggu
docker info --format '{{.ServerVersion}}'
docker ps --format 'table {{.Names}}\t{{.Ports}}\t{{.Status}}'
```

테스트 DB는 루프백 `127.0.0.1:55433`에서만 접근됩니다. `.env.step43.local`에는 이 테스트 DB의 무작위 비밀번호가 있으며 Git에서 무시됩니다. 이 파일을 삭제하거나 공유하지 마세요. 이후 같은 테스트 DB를 다시 시작할 때는 다음 명령을 사용합니다.

```powershell
docker start moagonggu-step43-pg-20261103
docker exec moagonggu-step43-pg-20261103 pg_isready -U moagonggu_step43 -d moagonggu_step43
```

컨테이너나 로컬 설정 파일이 없는 다른 컴퓨터에서는 새 격리 DB와 새 비밀번호를 만들어야 합니다. 기존 DB URL을 대입하지 마세요.

## 백엔드: PowerShell 또는 IntelliJ

새 PowerShell 창에서 테스트 DB 자격 증명을 **출력하지 않고** 프로세스 환경변수로 읽습니다. Java 17을 사용합니다.

```powershell
Set-Location C:\Users\user1\moagonggu\backend
$pgEnv = @{}
Get-Content ..\.env.step43.local | ForEach-Object {
  $pair = $_ -split '=', 2
  $pgEnv[$pair[0]] = $pair[1]
}
$env:DB_URL = 'jdbc:postgresql://localhost:55433/moagonggu_step43'
$env:DB_USERNAME = $pgEnv['POSTGRES_USER']
$env:DB_PASSWORD = $pgEnv['POSTGRES_PASSWORD']
$env:SPRING_JPA_HIBERNATE_DDL_AUTO = 'validate'
$env:APP_FRONTEND_URL = 'http://localhost:3000'
$env:APP_BACKEND_URL = 'http://localhost:8080'
$env:SMTP_ENABLED = 'false'
$env:REFUNDS_ENABLED = 'false'
.\gradlew.bat bootRun
```

IntelliJ에서는 기존 `BackendApplication` 실행 구성을 **복제**하고 복제본의 JDK를 17로 지정합니다. 위 환경변수를 복제본에만 입력하세요. 기존 실행 구성의 DB URL이나 자격 증명을 바꾸지 마세요. `DB_PASSWORD`는 로컬 파일에서 복사할 수 있지만 화면 공유·Git·문서에 노출하지 마세요.

백엔드가 시작되면 Flyway는 해당 테스트 DB에만 마이그레이션을 적용합니다. `SPRING_JPA_HIBERNATE_DDL_AUTO=validate`는 엔티티와 실제 테이블을 검증합니다. 확인 URL은 `http://localhost:8080/api/health`입니다.

## 프런트엔드

다른 PowerShell 창에서 실행합니다. PowerShell에서 `npm` 스크립트 실행이 막혀 있으면 `npm.cmd`를 사용합니다.

```powershell
Set-Location C:\Users\user1\moagonggu
$env:NEXT_PUBLIC_BACKEND_API_URL = 'http://localhost:8080'
npm.cmd run dev
```

브라우저에서 `http://localhost:3000`을 사용합니다. 프런트·백엔드 모두 `localhost`로 접속하세요. `127.0.0.1`과 `localhost`를 섞으면 세션 쿠키가 기대대로 전달되지 않을 수 있습니다. Next.js의 `NEXT_PUBLIC_*` 값은 실행 또는 빌드 전에 설정해야 합니다.

## 검증 범위와 데이터 분리

이 격리 DB에서 Flyway V1~V20, Hibernate `validate`, `pg_trgm`, `ix_group_buys_public_title_trgm`을 확인했습니다. 실제 HTTP 요청으로 이메일 가입·로그인·로그아웃, 세션·CSRF, 공구 등록·검색·상세, 테스트용 입금 계좌 정보 등록, 신청·예약·주문 상태를 확인했습니다. `Demo Bank`와 계좌번호는 **테스트 문자열**이며 은행 API나 실제 결제는 호출하지 않았습니다.

테스트 계정·공구·주문은 이 격리 DB 볼륨에만 남아 있습니다. 브라우저 수동 확인용으로는 별도의 테스트 계정을 직접 가입해 사용하세요. 신규 이메일 가입에는 SMTP가 필요하지 않습니다. 이미지 업로드는 Supabase Storage 설정이 없으면 사용할 수 없으므로, 이미지를 생략한 공구로 검증할 수 있습니다.

## 종료와 재시작

프런트엔드·백엔드를 실행한 PowerShell 창에서 각각 `Ctrl+C`를 누릅니다. IntelliJ로 실행했다면 복제한 실행 구성의 Stop 버튼을 누릅니다. DB를 중지해도 새 테스트 볼륨의 데이터는 유지됩니다.

```powershell
docker stop moagonggu-step43-pg-20261103
```

재시작할 때는 위 순서대로 Docker DB, 백엔드, 프런트엔드를 시작합니다. `docker rm`, `docker volume rm`, `docker compose down -v`, `DROP DATABASE`를 이 절차에 사용하지 않습니다.
