 TODOs
☐  Corrigir infra/release/README.full.md: imagens são puxadas do registry (não archives .tar) e a referência a `compose.yaml` deve ser `compose.full.yaml`
☐  Atualizar README.site.md, README.ai.md e README.database.md: remover seções de image-*.tar e o texto 'launcher loads the image archive', alinhando com run.sh/package-server.py
☐  Reconciliar SUBMIT_DEFAULT_TIMEOUT_MS: código/docs usam 2000 ms, mas compose.yaml, compose.full.yaml, compose.submit.yaml e .env.example usam 5000
☐  Revisar conflito de rede/porta do worker: subnet fixa 172.20.0.0/24 e SUBMIT_SERVER_IP=172.20.0.10 nos compose files, garantindo que `docker compose config` valide em todos os bundles
☐  Confirmar o funcionamento do submit sem sudo: cap_add NET_ADMIN/SYS_ADMIN e security_opt presentes nos compose de dev e release, e docs coerentes
☐  Corrigir link quebrado para docs/guides/troubleshooting.md em docs/getting-started/index.md
☐  Rodar make lint, testes e docker compose config nos arquivos alterados para validar as correções
Adicionei a lista de pendências com base na análise, sem alterar nenhum arquivo.

Resumo do que encontrei:
- Documentação de release desatualizada:  README.full.md  (e  README.site.md ,  README.ai.md ,  README.database.md ) ainda descrevem imagens  .tar , mas  run.sh / package-server.py  já puxam do registry. O ajuste anterior ainda adicionou  image-submit-*.tar  a essa seção, o que está incorreto. Além disso,  README.full.md  cita  compose.yaml  em vez de  compose.full.yaml .
- Timeout divergente: código e docs dizem  SUBMIT_DEFAULT_TIMEOUT_MS=2000 , enquanto os compose files e  .env.example  definem  5000 , o que muda o comportamento efetivo no Docker.
- Rede/porta do worker: subnet fixa  172.20.0.0/24  + IP fixo  172.20.0.10  nos compose files; vale validar se esse pin não gera conflito de pool com redes Docker existentes, mantendo o firewall funcional.
- Submit sem sudo: as capabilities ( NET_ADMIN ,  SYS_ADMIN ) e  security_opt  estão presentes tanto em  infra/compose.yaml  quanto nos compose de release; a documentação precisa continuar coerente com isso.
- Link quebrado:  docs/getting-started/index.md  aponta para  docs/guides/troubleshooting.md , que não existe.
- Validação final:  make lint , testes e  docker compose config  nos bundles de release.

Nenhuma dessas alterações foi executada ainda; a lista está apenas registrada.