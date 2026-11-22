import { afterNextRender, Component, DestroyRef, inject, Injector, input, signal } from '@angular/core';
import { DomSanitizer } from '@angular/platform-browser';
import { drawMap } from '../inicio/map';
import { SelecionarLocais } from './selecionar-locais';
import { Sessao } from './sessao';

type EtapaCadastro = 1 | 2 | 3 | 4 | 5;

@Component({ selector: 'urwork-formulario', standalone: true, imports: [SelecionarLocais], templateUrl: './formulario.html' })
export class FormularioConta {
  modo = input.required<'entrar' | 'cadastro' | 'perfil'>();
  readonly regraSenha = String.raw`(?=.*\p{Lu})(?=.*[\p{P}\p{S}])(?=(?:[^0-9]*[0-9]){2}).*`;
  private readonly emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
  finalidade = signal('');
  etapa = signal<EtapaCadastro>(1);
  podeAvancar = signal(false);
  erroEmail = signal('');
  erroCpf = signal('');
  challenge = signal('');
  emailVerificacao = signal('');
  codigo = signal('');
  erroCodigo = signal('');
  avisoReenvio = signal('');
  verificacaoBloqueada = signal(false);
  reenvioBloqueado = signal(false);
  cooldown = signal(0);
  reenviando = signal(false);
  pendente = signal(false);
  criada = signal(false);
  mensagem = signal('');
  mapa = inject(DomSanitizer).bypassSecurityTrustHtml(drawMap());
  private sessao = inject(Sessao);
  private componente = inject(DestroyRef);
  private injector = inject(Injector);
  private consultaAtiva = 0;
  private timerCooldown?: ReturnType<typeof setInterval>;

  constructor() {
    this.componente.onDestroy(() => this.pararCooldown());
  }

  alterarFinalidade(valor: string, form: HTMLFormElement) {
    this.finalidade.set(valor);
    this.agendarValidade(form);
  }

  aoDigitarCodigo(event: Event) {
    if (this.verificacaoBloqueada()) return;
    const input = event.target as HTMLInputElement;
    const limpo = input.value.replace(/[^0-9]/g, '').slice(0, 4);
    if (input.value !== limpo) input.value = limpo;
    this.codigo.set(limpo);
    this.erroCodigo.set('');
  }

  aoPressionarEnter(event: Event, form: HTMLFormElement) {
    if (this.modo() !== 'cadastro' || this.pendente() || this.reenviando()) return;
    const alvo = event.target as HTMLElement | null;
    if (alvo?.tagName === 'BUTTON' || alvo?.tagName === 'A' || alvo?.tagName === 'SELECT') return;
    event.preventDefault();
    const atual = this.etapa();
    if (atual < 4) {
      void this.avancar(form);
    } else if (atual === 4) {
      if (this.validarEtapa(form, 4, true)) form.requestSubmit();
    } else if (atual === 5 && !this.verificacaoBloqueada()) {
      void this.confirmarCodigo(form);
    }
  }

  agendarValidade(form: HTMLFormElement) {
    afterNextRender(() => this.atualizarValidade(form), { injector: this.injector });
  }

  atualizarValidade(form: HTMLFormElement) {
    if (this.modo() !== 'cadastro') return;
    const atual = this.etapa();
    if (atual === 5) return;
    this.podeAvancar.set(this.validarEtapa(form, atual, false));
  }

  async avancar(form: HTMLFormElement) {
    const atual = this.etapa();
    if (atual === 4 || atual === 5 || this.pendente()) return;
    if (!this.validarEtapa(form, atual, true)) {
      this.podeAvancar.set(false);
      return;
    }
    this.mensagem.set('');
    if (atual === 1 || atual === 2) {
      const disponivel = await this.verificarDisponibilidade(form, atual);
      if (!disponivel || this.etapa() !== atual || this.componente.destroyed) return;
      if (!this.validarEtapa(form, atual, true)) {
        this.podeAvancar.set(false);
        return;
      }
    }
    this.irParaEtapa((atual + 1) as EtapaCadastro, form);
  }

  voltar(form: HTMLFormElement) {
    const atual = this.etapa();
    if (atual <= 1 || atual === 5 || this.pendente()) return;
    this.mensagem.set('');
    this.erroEmail.set('');
    this.erroCpf.set('');
    this.irParaEtapa((atual - 1) as EtapaCadastro, form);
  }

  alterarEmail(form: HTMLFormElement) {
    if (this.pendente() || this.reenviando()) return;
    this.pararCooldown();
    this.verificacaoBloqueada.set(false);
    this.reenvioBloqueado.set(false);
    this.challenge.set('');
    this.codigo.set('');
    this.erroCodigo.set('');
    this.avisoReenvio.set('');
    this.mensagem.set('');
    this.irParaEtapa(1, form);
  }

  irParaEtapa(destino: EtapaCadastro, form: HTMLFormElement) {
    this.etapa.set(destino);
    afterNextRender(() => {
      if (destino < 5) this.atualizarValidade(form);
      const campo = form.querySelector<HTMLElement>(`.etapa[data-etapa="${destino}"] input:not([type=hidden]), .etapa[data-etapa="${destino}"] select`);
      campo?.focus();
    }, { injector: this.injector });
  }

  async confirmarCodigo(form: HTMLFormElement) {
    if (this.pendente() || this.reenviando() || this.verificacaoBloqueada() || this.etapa() !== 5) return;
    const campo = form.querySelector<HTMLInputElement>('.etapa[data-etapa="5"] input[name=codigo]');
    const valor = this.codigo();
    if (!/^[0-9]{4}$/.test(valor)) {
      this.erroCodigo.set('Digite o código de 4 dígitos enviado ao seu e-mail.');
      campo?.focus();
      return;
    }
    const challenge = this.challenge();
    if (!challenge) {
      this.erroCodigo.set('Sessão de verificação expirada. Volte para reenviar o cadastro.');
      campo?.focus();
      return;
    }

    this.pendente.set(true);
    this.erroCodigo.set('');
    this.avisoReenvio.set('');
    try {
      const resposta = await this.sessao.enviar('verificar-email', JSON.stringify({ challenge, codigo: valor }), true);
      if (this.componente.destroyed || this.etapa() !== 5 || this.challenge() !== challenge) return;
      if (resposta.status === 204 || resposta.ok) {
        this.pararCooldown();
        form.reset();
        this.verificacaoBloqueada.set(false);
        this.reenvioBloqueado.set(false);
        this.challenge.set('');
        this.emailVerificacao.set('');
        this.codigo.set('');
        this.finalidade.set('');
        this.erroEmail.set('');
        this.erroCpf.set('');
        this.etapa.set(1);
        this.podeAvancar.set(false);
        this.criada.set(true);
        afterNextRender(() => document.querySelector<HTMLElement>('.formBox h1')?.focus(), { injector: this.injector });
        return;
      }
      if (resposta.status === 400) {
        this.erroCodigo.set('Código incorreto. Confira os 4 dígitos e tente novamente.');
        campo?.focus();
      } else if (resposta.status === 423) {
        this.bloquearVerificacao(form);
      } else if (resposta.status === 404) {
        this.erroCodigo.set('Código expirado ou já utilizado. Clique em Alterar e-mail para reiniciar o cadastro.');
        campo?.focus();
      } else if (resposta.status === 429) {
        this.erroCodigo.set('Aguarde o intervalo de 60 segundos antes de tentar novamente.');
        campo?.focus();
      } else if (resposta.status === 409) {
        this.erroCodigo.set('E-mail ou CPF já cadastrado.');
        campo?.focus();
      } else {
        this.erroCodigo.set('Não foi possível verificar o código agora. Confira a conexão e tente novamente.');
        campo?.focus();
      }
    } catch {
      if (!this.componente.destroyed && this.etapa() === 5) {
        this.erroCodigo.set('Não foi possível verificar o código agora. Confira a conexão e tente novamente.');
        campo?.focus();
      }
    } finally {
      this.pendente.set(false);
    }
  }

  async reenviarCodigo(form: HTMLFormElement) {
    if (this.pendente() || this.reenviando() || this.verificacaoBloqueada() || this.reenvioBloqueado() || this.cooldown() > 0 || this.etapa() !== 5) return;
    const challenge = this.challenge();
    const campo = form.querySelector<HTMLInputElement>('.etapa[data-etapa="5"] input[name=codigo]');
    if (!challenge) {
      this.erroCodigo.set('Código expirado. Clique em Alterar e-mail para reiniciar o envio.');
      return;
    }

    this.reenviando.set(true);
    this.erroCodigo.set('');
    this.avisoReenvio.set('');
    try {
      const resposta = await this.sessao.enviar('reenviar-codigo', JSON.stringify({ challenge }), true);
      if (this.componente.destroyed || this.etapa() !== 5 || this.challenge() !== challenge) return;
      if (resposta.status === 204 || resposta.ok) {
        this.codigo.set('');
        if (campo) campo.value = '';
        this.avisoReenvio.set('Novo código enviado para seu e-mail.');
        this.iniciarCooldown(60);
        campo?.focus();
      } else if (resposta.status === 423) {
        this.pararCooldown();
        this.reenvioBloqueado.set(true);
        this.erroCodigo.set('Limite de reenvios atingido. Use o último código enviado para confirmar, ou clique em Alterar e-mail.');
        campo?.focus();
      } else if (resposta.status === 429) {
        this.erroCodigo.set('Aguarde o intervalo de 60 segundos antes de solicitar um novo código.');
        this.iniciarCooldown(60);
      } else if (resposta.status === 404) {
        this.erroCodigo.set('Código expirado. Clique em Alterar e-mail para enviar novamente.');
      } else if (resposta.status === 503) {
        this.erroCodigo.set('Envio de e-mail indisponível no momento. Tente novamente em instantes.');
      } else {
        this.erroCodigo.set('Não foi possível reenviar o código agora. Tente novamente.');
      }
    } catch {
      if (!this.componente.destroyed && this.etapa() === 5) {
        this.erroCodigo.set('Não foi possível reenviar o código agora. Confira a conexão e tente novamente.');
      }
    } finally {
      this.reenviando.set(false);
    }
  }

  private bloquearVerificacao(form: HTMLFormElement) {
    this.pararCooldown();
    this.verificacaoBloqueada.set(true);
    this.avisoReenvio.set('');
    this.erroCodigo.set('Verificação bloqueada por excesso de tentativas ou reenvios. Aguarde até 10 minutos após o último envio para reiniciar o cadastro com este e-mail, ou clique em Alterar e-mail para usar outro endereço.');
    afterNextRender(() => form.querySelector<HTMLButtonElement>('.etapa[data-etapa="5"] .secondary')?.focus(), { injector: this.injector });
  }

  private iniciarCooldown(segundos: number) {
    this.pararCooldown();
    this.cooldown.set(segundos);
    this.timerCooldown = setInterval(() => {
      const proximo = this.cooldown() - 1;
      if (proximo <= 0) {
        this.pararCooldown();
      } else {
        this.cooldown.set(proximo);
      }
    }, 1000);
  }

  private pararCooldown() {
    if (this.timerCooldown !== undefined) {
      clearInterval(this.timerCooldown);
      this.timerCooldown = undefined;
    }
    this.cooldown.set(0);
  }

  private async verificarDisponibilidade(form: HTMLFormElement, etapa: 1 | 2): Promise<boolean> {
    const nomeCampo = etapa === 1 ? 'email' : 'cpf';
    const campo = form.querySelector<HTMLInputElement>(`.etapa[data-etapa="${etapa}"] input[name=${nomeCampo}]`);
    if (!campo) return false;
    const valorEnviado = campo.value.trim();
    const erroSinal = etapa === 1 ? this.erroEmail : this.erroCpf;
    erroSinal.set('');

    const requisicao = ++this.consultaAtiva;
    this.pendente.set(true);
    try {
      const corpo = etapa === 1 ? { email: valorEnviado } : { cpf: valorEnviado };
      const resposta = await this.sessao.enviar('disponibilidade', JSON.stringify(corpo), true);
      if (requisicao !== this.consultaAtiva || campo.value.trim() !== valorEnviado || this.etapa() !== etapa || this.componente.destroyed) {
        return false;
      }
      if (resposta.status === 204 || resposta.ok) return true;
      if (resposta.status === 409) {
        erroSinal.set(etapa === 1 ? 'E-mail já cadastrado.' : 'CPF já cadastrado.');
      } else if (resposta.status === 400) {
        erroSinal.set(etapa === 1 ? 'Informe um e-mail válido.' : 'CPF inválido. Confira os dígitos informados.');
      } else {
        erroSinal.set('Não foi possível verificar agora. Confira a conexão e tente novamente.');
      }
      campo.focus();
      return false;
    } catch {
      if (requisicao === this.consultaAtiva && campo.value.trim() === valorEnviado && this.etapa() === etapa && !this.componente.destroyed) {
        erroSinal.set('Não foi possível verificar agora. Confira a conexão e tente novamente.');
        campo.focus();
      }
      return false;
    } finally {
      if (requisicao === this.consultaAtiva) this.pendente.set(false);
    }
  }

  private validarEtapa(form: HTMLFormElement, numero: 1 | 2 | 3 | 4, reportar: boolean): boolean {
    const container = form.querySelector<HTMLElement>(`.etapa[data-etapa="${numero}"]`);
    if (!container) return false;
    const controles = Array.from(container.querySelectorAll<HTMLInputElement | HTMLSelectElement>('input:not([type=hidden]), select'));
    for (const controle of controles) {
      if (controle.name === 'email') {
        const valor = controle.value.trim();
        const valido = Boolean(valor) && controle.checkValidity() && this.emailRegex.test(valor);
        if (!valido) {
          if (reportar) {
            controle.setCustomValidity(valor ? 'Informe um e-mail válido.' : '');
            controle.reportValidity();
            controle.setCustomValidity('');
            controle.focus();
          }
          return false;
        }
        continue;
      }
      if (!controle.checkValidity()) {
        if (reportar) {
          controle.reportValidity();
          controle.focus();
        }
        return false;
      }
      if (controle instanceof HTMLInputElement && controle.required && controle.type !== 'password' && !controle.value.trim()) {
        if (reportar) {
          controle.setCustomValidity('Preencha este campo.');
          controle.reportValidity();
          controle.setCustomValidity('');
          controle.focus();
        }
        return false;
      }
    }
    if (numero === 3) {
      if (!this.finalidade()) return false;
      const locais = Array.from(container.querySelectorAll<HTMLInputElement>('input[type=hidden][name=localidade]'));
      if (locais.some(local => !local.value.trim())) return false;
    }
    return true;
  }

  async enviar(event: SubmitEvent) {
    event.preventDefault();
    if (this.pendente() || this.reenviando()) return;
    const form = event.currentTarget as HTMLFormElement;
    const modo = this.modo();

    if (modo === 'cadastro') {
      if (this.etapa() < 4) {
        await this.avancar(form);
        return;
      }
      if (this.etapa() === 5) {
        await this.confirmarCodigo(form);
        return;
      }
      for (const passo of [1, 2, 3, 4] as const) {
        if (!this.validarEtapa(form, passo, false)) {
          this.irParaEtapa(passo, form);
          afterNextRender(() => this.validarEtapa(form, passo, true), { injector: this.injector });
          return;
        }
      }
    }

    const dados = new FormData(form);
    const email = String(dados.get('email') ?? '').trim();
    const password = String(dados.get('password') ?? '');
    this.pendente.set(true);
    this.mensagem.set('');
    try {
      let resposta: Response;
      if (modo === 'entrar') {
        resposta = await this.sessao.enviar('login', new URLSearchParams({ email, password }));
      } else {
        dados.delete('email');
        dados.delete('password');
        dados.delete('codigo');
        const username = String(dados.get('username') ?? '').trim();
        dados.delete('username');
        const locais = dados.getAll('localidade').map(String).filter(Boolean);
        if (locais.length) dados.set('localidade', locais.join('\n'));
        const perfil = Object.fromEntries(dados);
        const corpo = modo === 'cadastro' ? { username, email, password, perfil } : perfil;
        resposta = await this.sessao.enviar(modo, JSON.stringify(corpo), true);
      }
      if (!resposta.ok) {
        const erros: Record<number, string> = {
          400: 'Confira o CPF e os campos obrigatórios do perfil.',
          401: modo === 'entrar' ? 'E-mail ou senha incorretos.' : 'Sua sessão expirou. Entre novamente.',
          403: 'Sua sessão mudou. Tente novamente.',
          409: modo === 'cadastro' ? 'E-mail ou CPF já cadastrado, ou já existe uma verificação pendente para este e-mail.' : 'Não foi possível salvar o perfil. Confira o CPF.',
          429: 'Aguarde antes de solicitar um novo código para este e-mail.',
          503: 'Envio de e-mail indisponível no momento. Tente novamente em instantes.'
        };
        if (modo === 'perfil' && [401, 409].includes(resposta.status)) await this.sessao.consultar();
        this.mensagem.set(erros[resposta.status] ?? 'Serviço de contas indisponível.');
        return;
      }
      if (modo === 'cadastro') {
        const retorno = await resposta.json() as { challenge?: unknown };
        if (typeof retorno.challenge !== 'string' || !retorno.challenge) {
          this.mensagem.set('Não foi possível iniciar a verificação do e-mail. Tente novamente.');
          return;
        }
        this.verificacaoBloqueada.set(false);
        this.reenvioBloqueado.set(false);
        this.challenge.set(retorno.challenge);
        this.emailVerificacao.set(email);
        this.codigo.set('');
        this.erroCodigo.set('');
        this.avisoReenvio.set('');
        this.iniciarCooldown(60);
        this.irParaEtapa(5, form);
      } else {
        const mesmaTela = !this.componente.destroyed;
        if (!await this.sessao.consultar()) throw new Error();
        if (mesmaTela && (location.hash === '#entrar' || location.hash === '#perfil')) location.hash = 'conta';
      }
    } catch {
      this.mensagem.set('Não foi possível confirmar a operação. Confira a conexão e tente novamente.');
    } finally { this.pendente.set(false); }
  }
}
